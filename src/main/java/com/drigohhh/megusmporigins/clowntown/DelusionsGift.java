package com.drigohhh.megusmporigins.clowntown;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.compat.FtbTeamsCompat;
import com.drigohhh.megusmporigins.entity.clowntown.BigGiftEntity;
import com.drigohhh.megusmporigins.entity.clowntown.SmallGiftEntity;
import com.drigohhh.megusmporigins.entity.clowntown.SoapBubbleEntity;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.clowntown.ClownTownRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.FastColor;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// Delusion's Gift (skill 1 da Clown Town; o poder do NeoOrigins só roda /megusmp_origins_delusions_gift). Recarga de 45s, do
// MeguSMP Origins, contada a partir do arremesso, com o relógio do baú acima da fome (SkillClock.DELUSIONS_GIFT).
// - A palhaça arremessa o presente grande (um baú duplo natalino 10% menor, BigGiftEntity) num arco de arremesso de
//   basquete: ele sai sempre um pouco para cima de onde ela mira (THROW_LIFT) e cai pesado, a uns 10 blocos. Se acertar
//   alguém (que não seja aliado), ele cai aos pés da pessoa.
// - 1s depois de cair, ele sacode e explode (visual e som de creeper, sem quebrar blocos): 2 corações em raio 3, com o
//   empurrão normal do dano. Dele pulam 6 presentes pequenos (baús natalinos simples, SmallGiftEntity), que caem em até
//   7 blocos.
// - 0,5s depois de cair, cada pequeno abre a tampa e solta o efeito sorteado no arremesso (o mesmo para todos), em raio 4.
//   10s depois de abrir, eles somem numa fumaça.
// Os efeitos nunca pegam a palhaça nem os aliados (o time do FTB Teams e o que é deles, como no Mediador:
// MediadorAllies), nem jogadores no criativo/espectador; pegam os outros jogadores e os mobs. Cada alvo leva cada efeito
// no máximo uma vez por arremesso (o veneno da nuvem conta enquanto ele estiver nela). Os efeitos:
// - POISON: cada presente joga uma poção persistente 3 blocos para cima; onde ela cai fica uma nuvem de raio 4 até o
//   presente sumir. Quem está nela fica com Veneno I sem fim e, ao sair, ainda fica uns 5s envenenado. O veneno vem da
//   nuvem (como o vanilla), então o corpo de lata do Pinóquio enferruja e não pega o efeito, como numa nuvem normal.
// - BUBBLE: o alvo fica preso numa bolha de sabão (SoapBubbleEntity), sobe uns 4 blocos e boia; aos 10s ela estoura e
//   ele cai com o dano de queda normal. Nela ele não anda, mas ataca e usa itens.
// - SCRAMBLE: cada presente faz uma explosão de creeper (1 coração, empurrão leve) e o jogador atingido fica 10s com o
//   WASD embaralhado (ScrambledControls, uma ordem sorteada para cada um). Nos mobs, só a explosão.
// - POTION: cada presente joga uma poção arremessável 3 blocos para cima, sorteada no arremesso entre Lentidão II e
//   Fraqueza II (1 minuto) e Dano Instantâneo II. Como no vanilla, o Dano Instantâneo cura os
//   mortos-vivos.
// - 1% de chance de todos de uma vez; 1% de chance de nada (eles só abrem).
// As poções são de verdade (o visual e o respingo do vanilla), mas o efeito delas é trocado pelo daqui na hora do impacto
// (onProjectileImpact, LOWEST: o Pinóquio ainda vê o respingo antes, como numa poção normal).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class DelusionsGift {
    public static final int COOLDOWN_TICKS = 45 * 20;
    // A duração global dos efeitos (e de quanto tempo os presentes ficam abertos)
    public static final int EFFECT_TICKS = 10 * 20;
    private static final float THROW_SPEED = 0.95f;
    // Graus a mais para cima na saída (a poção vanilla usa 20): mirando reto, ele sobe uns 2 blocos antes de cair
    private static final float THROW_LIFT = -35.0f;

    private static final double BIG_RADIUS = 3.0;
    private static final float BIG_DAMAGE = 4.0f;
    public static final int SMALL_GIFTS = 6;
    private static final double SCATTER_RADIUS = 7.0;
    private static final double SCATTER_MIN = 1.5;

    private static final double AREA_RADIUS = 4.0;
    // A área de cada presente: de um pouco abaixo dele até uns blocos acima (quem pula não escapa)
    private static final double AREA_DOWN = 1.5;
    private static final double AREA_UP = 3.0;
    private static final double CLOUD_DOWN = 1.0;
    private static final double CLOUD_UP = 2.5;

    private static final float SCRAMBLE_DAMAGE = 2.0f;
    // Veneno I: renovado para POISON_REFILL_TICKS sempre que cai abaixo de POISON_LINGER_TICKS (sem bater sempre no
    // mesmo tique, que cortaria o dano do veneno); ao sair da nuvem, sobram de 5 a 6s
    private static final int POISON_LINGER_TICKS = 5 * 20;
    private static final int POISON_REFILL_TICKS = POISON_LINGER_TICKS + 25;
    private static final int SLOW_WEAK_AMPLIFIER = 1;
    private static final int POTION_TICKS = 60 * 20;
    private static final int HARMING_AMPLIFIER = 1;
    // A poção sobe uns 3 blocos (gravidade da poção: 0,05 por tick)
    private static final double POTION_UP_SPEED = 0.55;
    private static final String POTION_TAG = "megusmp_origins_gift_potion";

    public enum Effect { POISON, BUBBLE, SCRAMBLE, POTION }

    // Um arremesso: o dono, o efeito sorteado (o mesmo para os 6 presentes), a poção sorteada e quem já levou cada efeito
    public static final class GiftThrow {
        public final UUID owner;
        public final Set<Effect> effects;
        // A poção do efeito POTION (o efeito dela, com a duração já certa)
        final MobEffectInstance potion;
        private final Map<Effect, Set<UUID>> hit = new EnumMap<>(Effect.class);

        GiftThrow(UUID owner, Set<Effect> effects, MobEffectInstance potion) {
            this.owner = owner;
            this.effects = effects;
            this.potion = potion;
        }

        // A primeira vez que esse alvo leva esse efeito neste arremesso
        boolean firstHit(Effect effect, Entity target) {
            return hit.computeIfAbsent(effect, e -> new HashSet<>()).add(target.getUUID());
        }
    }

    // Só no servidor: as poções jogadas pelos presentes que ainda estão no ar, com o presente de cada uma
    private static final Map<UUID, SmallGiftEntity> POTIONS = new HashMap<>();

    private DelusionsGift() {}

    public static boolean isClownTown(Player player) {
        return player.getAttributeValue(ClownTownRegistry.CLOWN_TOWN) > 0;
    }

    // ===== A tecla =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_delusions_gift")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void use(ServerPlayer player) {
        if (!isClownTown(player) || !SkillClocks.freshPress(player, SkillClock.DELUSIONS_GIFT)
                || player.isSpectator() || player.isDeadOrDying()
                || SkillClocks.refuseIfCooling(player, player.getData(ClownTownRegistry.GIFT_USED), COOLDOWN_TICKS,
                "Delusion's Gift")) {
            return;
        }
        ServerLevel level = player.serverLevel();
        player.setData(ClownTownRegistry.GIFT_USED, level.getGameTime());
        BigGiftEntity gift = new BigGiftEntity(level, player, roll(player.getRandom(), player.getUUID()));
        gift.shootFromRotation(player, player.getXRot(), player.getYRot(), THROW_LIFT, THROW_SPEED, 1.0f);
        // O shoot vira o projétil pela conta das flechas; a frente do baú fica para onde a palhaça olha
        gift.setYRot(player.getYRot());
        gift.yRotO = player.getYRot();
        level.addFreshEntity(gift);
        player.swing(InteractionHand.MAIN_HAND, true);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WITCH_THROW, SoundSource.PLAYERS,
                1.0f, 0.6f);
    }

    // O sorteio do arremesso: 1% todos, 1% nada, e o resto dividido por igual entre os quatro efeitos
    private static GiftThrow roll(RandomSource random, UUID owner) {
        int roll = random.nextInt(100);
        Set<Effect> effects;
        if (roll == 0) {
            effects = EnumSet.allOf(Effect.class);
        } else if (roll == 1) {
            effects = EnumSet.noneOf(Effect.class);
        } else {
            effects = EnumSet.of(Effect.values()[random.nextInt(Effect.values().length)]);
        }
        MobEffectInstance potion = switch (random.nextInt(3)) {
            case 0 -> new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, EFFECT_TICKS, SLOW_WEAK_AMPLIFIER);
            case 1 -> new MobEffectInstance(MobEffects.WEAKNESS, EFFECT_TICKS, SLOW_WEAK_AMPLIFIER);
            default -> new MobEffectInstance(MobEffects.HARM, 1, HARMING_AMPLIFIER);
        };
        return new GiftThrow(owner, effects, potion);
    }

    // ===== Quem é atingido =====

    // A palhaça e os aliados dela (com ela fora do jogo, só os jogadores do time contam)
    public static boolean spared(ServerLevel level, UUID owner, Entity entity) {
        if (entity.getUUID().equals(owner)) {
            return true;
        }
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(owner);
        if (player != null) {
            return MediadorAllies.isAlly(player, entity);
        }
        return entity instanceof Player other && FtbTeamsCompat.sameTeam(owner, other.getUUID());
    }

    private static List<LivingEntity> targets(ServerLevel level, UUID owner, Vec3 center, double radius, double down,
                                              double up) {
        AABB box = new AABB(center.x - radius - 1, center.y - down, center.z - radius - 1,
                center.x + radius + 1, center.y + up, center.z + radius + 1);
        return level.getEntitiesOfClass(LivingEntity.class, box, entity -> entity.isAlive() && !entity.isSpectator()
                && !(entity instanceof ArmorStand) && !(entity instanceof Player player && player.isCreative())
                && inArea(entity, center, radius, down, up) && !spared(level, owner, entity));
    }

    private static boolean inArea(Entity entity, Vec3 center, double radius, double down, double up) {
        double dx = entity.getX() - center.x;
        double dz = entity.getZ() - center.z;
        double reach = radius + entity.getBbWidth() / 2;
        double dy = entity.getY() - center.y;
        return dx * dx + dz * dz <= reach * reach && dy >= -down && dy <= up;
    }

    @Nullable
    private static ServerPlayer owner(ServerLevel level, GiftThrow giftThrow) {
        return level.getServer().getPlayerList().getPlayer(giftThrow.owner);
    }

    // ===== O presente grande =====

    // Só no servidor: a explosão do presente grande e os pequenos pulando dele
    public static void explode(BigGiftEntity gift, GiftThrow giftThrow) {
        ServerLevel level = (ServerLevel) gift.level();
        Vec3 center = gift.position();
        explosionFx(level, center.add(0.0, 0.4, 0.0), true);
        ServerPlayer owner = owner(level, giftThrow);
        for (LivingEntity target : targets(level, giftThrow.owner, center, BIG_RADIUS, AREA_DOWN, AREA_UP)) {
            target.hurt(level.damageSources().explosion(gift, owner), BIG_DAMAGE);
        }
        RandomSource random = gift.getRandom();
        double start = random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < SMALL_GIFTS; i++) {
            // Espalhados em volta, um em cada fatia (com um desvio), a uma distância ao acaso por igual na área
            double angle = start + (i + (random.nextDouble() - 0.5) * 0.6) * Math.PI * 2 / SMALL_GIFTS;
            double distance = Math.max(SCATTER_MIN, SCATTER_RADIUS * Math.sqrt(random.nextDouble()));
            double dx = Math.cos(angle) * distance;
            double dz = Math.sin(angle) * distance;
            level.addFreshEntity(new SmallGiftEntity(level, center.add(0.0, 0.3, 0.0), dx, dz, giftThrow));
        }
    }

    private static void explosionFx(ServerLevel level, Vec3 at, boolean big) {
        level.sendParticles(big ? ParticleTypes.EXPLOSION_EMITTER : ParticleTypes.EXPLOSION, at.x, at.y, at.z, 1,
                0.0, 0.0, 0.0, 0.0);
        RandomSource random = level.getRandom();
        level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS,
                big ? 4.0f : 1.5f, (1.0f + (random.nextFloat() - random.nextFloat()) * 0.2f) * 0.7f);
    }

    // ===== Os presentes pequenos =====

    // Só no servidor: o presente abriu e solta o efeito do arremesso
    public static void open(SmallGiftEntity gift, GiftThrow giftThrow) {
        ServerLevel level = (ServerLevel) gift.level();
        Vec3 center = gift.position();
        level.playSound(null, center.x, center.y, center.z, SoundEvents.CHEST_OPEN, SoundSource.PLAYERS, 0.8f, 1.2f);
        ServerPlayer owner = owner(level, giftThrow);
        Set<Effect> effects = giftThrow.effects;
        if (effects.contains(Effect.SCRAMBLE)) {
            explosionFx(level, center.add(0.0, 0.4, 0.0), false);
            for (LivingEntity target : targets(level, giftThrow.owner, center, AREA_RADIUS, AREA_DOWN, AREA_UP)) {
                if (giftThrow.firstHit(Effect.SCRAMBLE, target)) {
                    target.hurt(level.damageSources().explosion(gift, owner), SCRAMBLE_DAMAGE);
                    if (target instanceof ServerPlayer player && player.isAlive()) {
                        ScrambledControls.apply(player, EFFECT_TICKS, owner != null ? owner : gift);
                    }
                }
            }
        }
        if (effects.contains(Effect.BUBBLE)) {
            for (LivingEntity target : targets(level, giftThrow.owner, center, AREA_RADIUS, AREA_DOWN, AREA_UP)) {
                if (target.isAlive() && giftThrow.firstHit(Effect.BUBBLE, target)) {
                    SoapBubbleEntity.wrap(level, target);
                }
            }
        }
        if (effects.contains(Effect.POISON)) {
            ItemStack stack = new ItemStack(Items.LINGERING_POTION);
            stack.set(DataComponents.POTION_CONTENTS, new PotionContents(Potions.POISON));
            launchPotion(level, gift, stack, owner);
        }
        if (effects.contains(Effect.POTION)) {
            ItemStack stack = new ItemStack(Items.SPLASH_POTION);
            stack.set(DataComponents.POTION_CONTENTS,
                    new PotionContents(Optional.empty(), Optional.empty(), List.of(giftThrow.potion)));
            launchPotion(level, gift, stack, owner);
        }
    }

    // A poção sai da tampa aberta e sobe uns 3 blocos antes de cair
    private static void launchPotion(ServerLevel level, SmallGiftEntity gift, ItemStack stack,
                                     @Nullable ServerPlayer owner) {
        ThrownPotion potion = new ThrownPotion(level, gift.getX(), gift.getY() + 0.7, gift.getZ());
        potion.setItem(stack);
        if (owner != null) {
            potion.setOwner(owner);
        }
        RandomSource random = level.getRandom();
        potion.setDeltaMovement((random.nextDouble() - 0.5) * 0.05, POTION_UP_SPEED, (random.nextDouble() - 0.5) * 0.05);
        potion.getPersistentData().putBoolean(POTION_TAG, true);
        POTIONS.put(potion.getUUID(), gift);
        level.addFreshEntity(potion);
        level.playSound(null, gift.getX(), gift.getY(), gift.getZ(), SoundEvents.SPLASH_POTION_THROW,
                SoundSource.PLAYERS, 0.6f, 0.8f + random.nextFloat() * 0.3f);
    }

    // As poções dos presentes: o visual do respingo do vanilla, com o efeito daqui. LOWEST: depois dos outros (o
    // Pinóquio vê o respingo antes, como numa poção normal). Uma poção dos presentes nunca faz o efeito vanilla, nem
    // depois que o presente sumiu.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof ThrownPotion potion) || !(potion.level() instanceof ServerLevel level)
                || !potion.getPersistentData().getBoolean(POTION_TAG)) {
            return;
        }
        event.setCanceled(true);
        SmallGiftEntity gift = POTIONS.remove(potion.getUUID());
        ItemStack stack = potion.getItem();
        PotionContents contents = stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        boolean instant = false;
        for (MobEffectInstance effect : contents.getAllEffects()) {
            instant |= effect.getEffect().value().isInstantenous();
        }
        level.levelEvent(instant ? 2007 : 2002, potion.blockPosition(), contents.getColor());
        Vec3 at = potion.position();
        potion.discard();
        GiftThrow giftThrow = gift == null ? null : gift.giftThrow();
        if (giftThrow == null || gift.isRemoved()) {
            return;
        }
        if (stack.is(Items.LINGERING_POTION)) {
            startCloud(level, gift, giftThrow, at);
        } else {
            splash(level, potion, giftThrow, at);
        }
    }

    private static void splash(ServerLevel level, ThrownPotion potion, GiftThrow giftThrow, Vec3 at) {
        ServerPlayer owner = owner(level, giftThrow);
        Entity source = owner != null ? owner : potion;
        for (LivingEntity target : targets(level, giftThrow.owner, at, AREA_RADIUS, AREA_DOWN, AREA_UP)) {
            if (!giftThrow.firstHit(Effect.POTION, target)) {
                continue;
            }
            MobEffect effect = giftThrow.potion.getEffect().value();
            if (effect.isInstantenous()) {
                effect.applyInstantenousEffect(potion, owner, target, giftThrow.potion.getAmplifier(), 1.0);
            } else {
                // A Lentidão e a Fraqueza das poções duram 1 minuto (em jogadores e mobs)
                target.addEffect(new MobEffectInstance(giftThrow.potion.getEffect(), POTION_TICKS,
                        giftThrow.potion.getAmplifier()), source);
            }
        }
    }

    // A nuvem de veneno: a do vanilla, só como visual (sem efeito nenhum dentro), até o presente sumir
    private static void startCloud(ServerLevel level, SmallGiftEntity gift, GiftThrow giftThrow, Vec3 at) {
        AreaEffectCloud cloud = new AreaEffectCloud(level, at.x, at.y, at.z);
        cloud.setRadius((float) AREA_RADIUS);
        cloud.setRadiusOnUse(0.0f);
        cloud.setRadiusPerTick(0.0f);
        cloud.setDurationOnUse(0);
        cloud.setWaitTime(0);
        cloud.setDuration(Math.max(1, gift.openTicksLeft()));
        cloud.setParticle(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT,
                FastColor.ARGB32.opaque(MobEffects.POISON.value().getColor())));
        ServerPlayer owner = owner(level, giftThrow);
        if (owner != null) {
            cloud.setOwner(owner);
        }
        level.addFreshEntity(cloud);
        gift.setCloud(cloud);
    }

    // A cada tick, com a nuvem do presente no chão: Veneno I em quem está nela (vindo da nuvem, como no vanilla)
    public static void tickCloud(SmallGiftEntity gift, GiftThrow giftThrow, AreaEffectCloud cloud) {
        ServerLevel level = (ServerLevel) gift.level();
        for (LivingEntity target : targets(level, giftThrow.owner, cloud.position(), AREA_RADIUS, CLOUD_DOWN, CLOUD_UP)) {
            MobEffectInstance poison = target.getEffect(MobEffects.POISON);
            if (poison == null || (poison.getAmplifier() == 0 && poison.getDuration() < POISON_LINGER_TICKS)) {
                target.addEffect(new MobEffectInstance(MobEffects.POISON, POISON_REFILL_TICKS, 0), cloud);
            }
        }
    }

    // Só no servidor: o presente sumiu (a fumaça é dele); as poções dele que ainda estão no ar não fazem mais nada
    public static void forget(SmallGiftEntity gift) {
        POTIONS.values().removeIf(owner -> owner == gift);
    }

    public static void poof(ServerLevel level, Vec3 at) {
        level.sendParticles(ParticleTypes.POOF, at.x, at.y + 0.4, at.z, 14, 0.3, 0.25, 0.3, 0.02);
        level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.4, at.z, 6, 0.25, 0.2, 0.25, 0.01);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.4f,
                1.6f + level.getRandom().nextFloat() * 0.3f);
    }

    // ===== A bolha =====

    // O vanilla desmonta quem aperta a tecla de agachar (Player.rideTick); na bolha ele fica preso até ela estourar.
    // Morrer, teleportar e trocar de dimensão continuam soltando (como na vassoura da Bruxa, SpectralBroom.onDismount).
    @SubscribeEvent
    public static void onDismount(EntityMountEvent event) {
        if (event.isDismounting() && event.getEntityBeingMounted() instanceof SoapBubbleEntity bubble
                && event.getEntityMounting().isShiftKeyDown() && bubble.holds(event.getEntityMounting())) {
            event.setCanceled(true);
        }
    }

    // ===== O relógio =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        long used = player.getData(ClownTownRegistry.GIFT_USED);
        SkillClocks.sync(player, SkillClock.DELUSIONS_GIFT, isClownTown(player), 0L, 0, 0L, 0,
                used == 0L ? 0L : used + COOLDOWN_TICKS, COOLDOWN_TICKS);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        POTIONS.clear();
    }
}
