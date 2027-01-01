package com.drigohhh.megusmporigins.superiorum;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.item.oath.DivineAppleItem;
import com.drigohhh.megusmporigins.registry.superiorum.SuperiorUmRegistry;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.CandleCakeBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Presságio da Destruição, a passiva principal do Superior Um (o dia e a noite vêm de SuperiorUm.phaseOf):
// - Dia (sem o Protetor Solar): Fraqueza II e Fome II (ambiente, sem partículas, com ícone), renovadas enquanto durar. No
//   sol direto (céu aberto na altura dos olhos, sem chuva nem água; o capacete não protege), ela pega fogo depois de
//   SUN_TICKS (10s) seguidos, e o fogo é renovado enquanto ela continuar no sol. Até lá a pele solta fumaça, chia e a
//   contagem aparece acima da hotbar; sair do sol zera a contagem.
// - Noite: Força II, Visão Noturna (infinita, sem piscar, no esquema do Megalodon) e Regeneração III.
// - O Protetor Solar (SuperiorUmRegistry.SUNSCREEN_EFFECT): enquanto durar, nada disso do dia (as penalidades somem na
//   hora em que ela bebe, ver SunscreenItem).
// - Ao matar qualquer ser vivo (menos suporte de armadura), de dia ou de noite: +KILL_FOOD de fome (8 coxinhas) e
//   +KILL_SATURATION de saturação, com um rastro de sangue do corpo até ela.
// - Dieta: só carne crua (a tag comum c:foods/raw_meat) e carne podre, sem a Fome que elas dão. Qualquer outra comida e
//   o bolo são recusados. As Maçãs Divinas (juramentos) e as bebidas continuam liberadas.
// - Quem a ferir (um golpe ou o projétil de um ser vivo) tem CURSE_CHANCE de receber, por CURSE_TICKS (3s), um efeito
//   sorteado entre Veneno, Wither, Náusea, Fome e Cegueira.
// Os efeitos dados aqui duram pouco e são renovados: ao virar dia ou noite, os da outra fase acabam sozinhos em
// segundos (sem apagar uma poção que estivesse escondida debaixo deles).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class OmenOfDestruction {
    private static final int EFFECT_INTERVAL = 10;
    private static final int EFFECT_TICKS = 50;
    private static final int EFFECT_REFRESH = 30;
    private static final int SUN_TICKS = 10 * 20;
    private static final int BURN_SECONDS = 8;
    private static final int KILL_FOOD = 16;
    private static final float KILL_SATURATION = 8.0f;
    private static final float CURSE_CHANCE = 0.10f;
    private static final int CURSE_TICKS = 3 * 20;
    private static final List<Holder<MobEffect>> CURSES = List.of(MobEffects.POISON, MobEffects.WITHER,
            MobEffects.CONFUSION, MobEffects.HUNGER, MobEffects.BLINDNESS);

    // Só no servidor: há quantos ticks seguidos ela está no sol
    private static final Map<UUID, Integer> SUN = new HashMap<>();

    private OmenOfDestruction() {}

    // ===== Dia e noite =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!SuperiorUm.isSuperiorUm(player) || !player.isAlive()) {
            if (SUN.remove(player.getUUID()) != null) {
                keepNightVision(player, false);
            }
            return;
        }
        SuperiorUm.Phase phase = SuperiorUm.phaseOf(player.level());
        boolean protectedFromSun = player.hasEffect(SuperiorUmRegistry.SUNSCREEN_EFFECT);
        boolean dayPenalty = phase == SuperiorUm.Phase.DAY && !protectedFromSun;
        boolean night = phase == SuperiorUm.Phase.NIGHT;
        if (player.tickCount % EFFECT_INTERVAL == 0) {
            if (dayPenalty) {
                keep(player, MobEffects.WEAKNESS, 1);
                keep(player, MobEffects.HUNGER, 1);
            }
            if (night) {
                keep(player, MobEffects.DAMAGE_BOOST, 1);
                keep(player, MobEffects.REGENERATION, 2);
            }
            keepNightVision(player, night);
        }
        sunburn(player, dayPenalty);
    }

    // No sol direto por SUN_TICKS seguidos: fogo. Antes disso, o aviso
    private static void sunburn(ServerPlayer player, boolean dayPenalty) {
        if (!dayPenalty || player.getAbilities().invulnerable || !inSun(player)) {
            SUN.put(player.getUUID(), 0);
            return;
        }
        int ticks = SUN.merge(player.getUUID(), 1, Integer::sum);
        ServerLevel level = player.serverLevel();
        if (ticks >= SUN_TICKS) {
            if (player.getRemainingFireTicks() < 40) {
                player.igniteForSeconds(BURN_SECONDS);
            }
            if (ticks % 20 == 0) {
                player.displayClientMessage(Component.translatable("message.megusmp_origins.superior_um.burning")
                        .withStyle(ChatFormatting.GOLD), true);
            }
            return;
        }
        if (ticks % 4 == 0) {
            level.sendParticles(ParticleTypes.SMOKE, player.getX(), player.getY() + player.getBbHeight() * 0.6, player.getZ(),
                    2 + ticks * 4 / SUN_TICKS, 0.3, 0.5, 0.3, 0.01);
        }
        if (ticks % 20 == 0) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRE_EXTINGUISH,
                    SoundSource.PLAYERS, 0.15f + 0.35f * ticks / SUN_TICKS, 1.6f);
            int seconds = (SUN_TICKS - ticks + 19) / 20;
            player.displayClientMessage(Component.translatable("message.megusmp_origins.superior_um.sun", seconds)
                    .withStyle(ChatFormatting.GOLD), true);
        }
    }

    // Céu aberto na altura dos olhos, sem chuva, água nem neve fofa (como o sol dos zumbis, mas o capacete não protege)
    private static boolean inSun(ServerPlayer player) {
        BlockPos eyes = BlockPos.containing(player.getX(), player.getEyeY(), player.getZ());
        return !player.isInWaterRainOrBubble() && !player.isInPowderSnow && !player.wasInPowderSnow
                && player.level().canSeeSky(eyes);
    }

    // O efeito (ambiente, sem partículas, com ícone) renovado enquanto a fase durar. Uma poção mais forte fica; uma mais
    // fraca fica escondida debaixo dele e volta quando ele acaba
    private static void keep(ServerPlayer player, Holder<MobEffect> effect, int amplifier) {
        MobEffectInstance current = player.getEffect(effect);
        if (current == null || (current.getAmplifier() <= amplifier && !current.isInfiniteDuration()
                && current.getDuration() < EFFECT_REFRESH)) {
            player.addEffect(new MobEffectInstance(effect, EFFECT_TICKS, amplifier, true, false, true));
        }
    }

    // As penalidades do dia que foram dadas aqui (o Protetor Solar as tira na hora)
    public static void clearDayPenalties(ServerPlayer player) {
        removeOurs(player, MobEffects.WEAKNESS, 1);
        removeOurs(player, MobEffects.HUNGER, 1);
        SUN.put(player.getUUID(), 0);
        if (player.getRemainingFireTicks() > 0 && player.isOnFire()) {
            player.clearFire();
        }
    }

    private static void removeOurs(ServerPlayer player, Holder<MobEffect> effect, int amplifier) {
        MobEffectInstance current = player.getEffect(effect);
        if (current != null && current.isAmbient() && !current.isVisible() && current.getAmplifier() == amplifier
                && !current.isInfiniteDuration() && current.getDuration() <= EFFECT_TICKS) {
            player.removeEffect(effect);
        }
    }

    // A Visão Noturna infinita da noite (o mesmo esquema do Megalodon: só tira a que foi dada aqui, uma poção fica)
    private static void keepNightVision(ServerPlayer player, boolean on) {
        MobEffectInstance current = player.getEffect(MobEffects.NIGHT_VISION);
        boolean ours = current != null && current.isInfiniteDuration() && current.isAmbient() && !current.isVisible()
                && current.showIcon() && current.getAmplifier() == 0;
        if (on) {
            if (current == null) {
                player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, MobEffectInstance.INFINITE_DURATION, 0,
                        true, false, true));
            }
        } else if (ours) {
            player.removeEffect(MobEffects.NIGHT_VISION);
        }
    }

    // ===== Ao matar: a fome saciada =====

    // LOWEST e só se ninguém cancelou (um totem, o PlayerRevive): a morte de verdade
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (!(event.getSource().getEntity() instanceof ServerPlayer killer) || victim == killer
                || victim instanceof ArmorStand || !SuperiorUm.isSuperiorUm(killer) || !killer.isAlive()) {
            return;
        }
        FoodData food = killer.getFoodData();
        int foodLevel = Math.min(20, food.getFoodLevel() + KILL_FOOD);
        food.setFoodLevel(foodLevel);
        food.setSaturation(Math.min(foodLevel, food.getSaturationLevel() + KILL_SATURATION));
        // O sangue do corpo correndo até ela
        if (killer.level() == victim.level()) {
            ServerLevel level = killer.serverLevel();
            Vec3 from = victim.getBoundingBox().getCenter();
            Vec3 to = killer.position().add(0.0, killer.getBbHeight() * 0.6, 0.0);
            int points = (int) Math.min(24, Math.max(4, from.distanceTo(to) * 2));
            ParticleBatch batch = new ParticleBatch(level);
            for (int i = 0; i <= points; i++) {
                Vec3 at = from.lerp(to, (double) i / points);
                batch.add(SuperiorUm.BLOOD_DUST, at.x, at.y, at.z, 1, 0.05, 0.05, 0.05, 0.0);
            }
            batch.add(SuperiorUm.CRIMSON_DUST, to.x, to.y, to.z, 8, 0.25, 0.3, 0.25, 0.0);
            batch.send();
            level.playSound(null, killer.getX(), killer.getY(), killer.getZ(), SoundEvents.GENERIC_DRINK,
                    SoundSource.PLAYERS, 0.8f, 0.5f);
        }
    }

    // ===== Dieta: só carne crua =====

    // Nos dois lados (o atributo é sincronizado): a comida proibida nem começa a ser comida
    @SubscribeEvent
    public static void onStartEating(LivingEntityUseItemEvent.Start event) {
        if (!(event.getEntity() instanceof Player player) || !SuperiorUm.isSuperiorUm(player)) {
            return;
        }
        ItemStack stack = event.getItem();
        if (stack.getFoodProperties(player) == null || isAllowedFood(stack)) {
            return;
        }
        event.setCanceled(true);
        refuse(player);
    }

    private static boolean isAllowedFood(ItemStack stack) {
        return stack.is(SuperiorUm.RAW_MEAT) || stack.is(Items.ROTTEN_FLESH) || stack.getItem() instanceof DivineAppleItem
                || stack.getUseAnimation() == UseAnim.DRINK;
    }

    // A Fome do frango cru e da carne podre não pega nela (a Fome II do dia, que é dela, fica)
    @SubscribeEvent
    public static void onFinishEating(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !SuperiorUm.isSuperiorUm(player)) {
            return;
        }
        ItemStack stack = event.getItem();
        if (!stack.is(SuperiorUm.RAW_MEAT) && !stack.is(Items.ROTTEN_FLESH)) {
            return;
        }
        MobEffectInstance hunger = player.getEffect(MobEffects.HUNGER);
        if (hunger != null && !hunger.isAmbient()) {
            player.removeEffect(MobEffects.HUNGER);
        }
    }

    // O bolo é comido com o clique no bloco
    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (!SuperiorUm.isSuperiorUm(player) || !player.canEat(false)) {
            return;
        }
        Block block = player.level().getBlockState(event.getPos()).getBlock();
        if (block instanceof CakeBlock || block instanceof CandleCakeBlock) {
            event.setUseBlock(TriState.FALSE);
            refuse(player);
        }
    }

    private static void refuse(Player player) {
        if (player instanceof ServerPlayer) {
            player.displayClientMessage(Component.translatable("message.megusmp_origins.superior_um.diet")
                    .withStyle(ChatFormatting.DARK_RED), true);
        }
    }

    // ===== A maldição de quem a fere =====

    @SubscribeEvent
    public static void onDamaged(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !SuperiorUm.isSuperiorUm(player)
                || !(event.getSource().getEntity() instanceof LivingEntity attacker) || attacker == player
                || !attacker.isAlive() || event.getNewDamage() <= 0.0f) {
            return;
        }
        if (player.getRandom().nextFloat() >= CURSE_CHANCE) {
            return;
        }
        Holder<MobEffect> curse = CURSES.get(player.getRandom().nextInt(CURSES.size()));
        attacker.addEffect(new MobEffectInstance(curse, CURSE_TICKS, 0, false, true, true), player);
        if (attacker.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.WITCH, attacker.getX(), attacker.getY() + attacker.getBbHeight() * 0.6,
                    attacker.getZ(), 14, 0.35, 0.5, 0.35, 0.05);
            level.playSound(null, attacker.getX(), attacker.getY(), attacker.getZ(), SoundEvents.EVOKER_CAST_SPELL,
                    SoundSource.PLAYERS, 0.6f, 1.4f);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        SUN.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        SUN.clear();
    }
}
