package com.drigohhh.megusmporigins.pinoquio;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.pinoquio.PinoquioRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Minha boneca de lata bateu o nariz no chão: o corpo de metal do Pinóquio enferruja (o power do NeoOrigins dá a marca,
// a imunidade a fogo, lava, Veneno e Wither, o não se afogar e a visão na lava; daqui para frente é o MeguSMP Origins, e o
// afundar na água e na lava fica em RustingBodyClient).
// - Como o fogo e a lava não o ferem, ele também não fica em chamas.
// - A lubrificação (atributo megusmp_origins:lubrication, barra no lugar da fome em RustBarHud) esvazia em 30 min, 50x mais rápido
//   em contato com água ou chuva (com um aviso discreto), e enche inteira em 1 min num banho de lava (bloco de lava ou
//   caldeirão com lava), com fumaça ao entrar. Zerada, ele fica enferrujado: Lentidão III e Fadiga de Mineração III até
//   voltar à lava. Ela fica parada enquanto ele está petrificado ou em forma de coração, e passa para o corpo novo ao
//   morrer.
// - Nenhuma poção faz efeito nele: de beber (até a garrafa d'água), arremessável, persistente (a nuvem) e flecha com
//   efeito. Os efeitos e a cura ou o dano instantâneo dela são anulados, e cada uma tira 20% da barra e dá 5s de Oxidação.
// - Na forma de coração ele não é de metal (hasMetalBody): não afunda, não enferruja e as poções funcionam nele como em
//   qualquer um. A lubrificação e a Oxidação que estiver correndo ficam guardadas e voltam quando ele voltar ao corpo.
// - No Evoluído ("Já não sou 100% de metal") a lubrificação continua (esvazia em 30 min, enche na lava, zerada
//   enferruja), mas a água e a chuva não aceleram mais, as poções funcionam nele e ele não afunda: nada devagar
//   (RustingBodyClient). Continua imune a fogo, lava, Veneno e Wither e sem se afogar.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class RustingBody {
    private static final double MAX = PinoquioRegistry.MAX_LUBRICATION;
    private static final int UPDATE_TICKS = 20;
    // Por segundo: esvazia em 30 min, 50x mais rápido molhado (36s), e enche em 1 min na lava
    private static final double DRAIN_PER_SECOND = MAX / (30 * 60);
    private static final double WET_DRAIN_MULTIPLIER = 50.0;
    private static final double LAVA_FILL_PER_SECOND = MAX / 60;
    private static final double POTION_RUST = 0.2 * MAX;
    private static final int OXIDATION_TICKS = 5 * 20;
    // Enferrujado: Lentidão III e Fadiga de Mineração III, renovadas a cada segundo
    private static final int RUSTED_AMPLIFIER = 2;
    private static final int RUSTED_EFFECT_TICKS = 40;
    private static final int LAVA_SMOKE_TICKS = 10;
    // Alcance do respingo de uma poção arremessável (o mesmo do ThrownPotion vanilla)
    private static final double SPLASH_RADIUS_SQR = 16.0;
    private static final DustParticleOptions RUST_DUST = new DustParticleOptions(new Vector3f(0.55f, 0.23f, 0.05f), 1.0f);

    // Jogadores atingidos por uma poção neste tick (dono → gameTime): os efeitos e a cura ou o dano instantâneo dela,
    // aplicados logo em seguida pelo vanilla, são anulados
    private static final Map<UUID, Long> EXPOSED = new HashMap<>();
    // Último tick em que uma poção cobrou a ferrugem (uma cobrança por tick, mesmo com vários efeitos na mesma poção)
    private static final Map<UUID, Long> LAST_RUST = new HashMap<>();
    private static final Set<UUID> RUSTED = new HashSet<>();
    private static final Set<UUID> BATHING = new HashSet<>();
    // A Oxidação que estava correndo quando ele virou coração (ticks restantes): volta quando ele voltar ao corpo
    private static final Map<UUID, Integer> STASHED_OXIDATION = new HashMap<>();
    // Os efeitos do próprio corpo de lata (Oxidação, ferrugem) passam pelo filtro de poções
    private static boolean applyingOwn;

    private RustingBody() {}

    // Vale nos dois lados: os atributos são sincronizados
    public static boolean hasRustingBody(Player player) {
        return player.getAttributeValue(PinoquioRegistry.RUSTING_BODY) > 0;
    }

    // O corpo de metal valendo agora: na forma de coração e no Evoluído o Pinóquio não afunda e as poções funcionam nele
    // como em qualquer um (na forma de coração ele também não enferruja: a lubrificação fica guardada até ele voltar ao
    // corpo). Vale nos dois lados: os atributos são sincronizados
    public static boolean hasMetalBody(Player player) {
        return hasRustingBody(player) && !ClockworkBody.isHeartForm(player) && !PainBar.isEvolved(player);
    }

    public static double lubrication(Player player) {
        return player.getAttributeBaseValue(PinoquioRegistry.LUBRICATION);
    }

    private static void setLubrication(Player player, double value) {
        AttributeInstance instance = player.getAttribute(PinoquioRegistry.LUBRICATION);
        if (instance != null) {
            instance.setBaseValue(Mth.clamp(value, 0.0, MAX));
        }
    }

    // ===== A barra =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !hasRustingBody(player)) {
            return;
        }
        // Petrificado ou em forma de coração, o corpo de lata fica parado como está
        if (ClockworkBody.state(player) != ClockworkBody.NORMAL) {
            BATHING.remove(player.getUUID());
            clearRusted(player);
            if (ClockworkBody.isHeartForm(player)) {
                stashOxidation(player);
            }
            return;
        }
        restoreOxidation(player);

        boolean bathing = isBathing(player);
        if (bathing && BATHING.add(player.getUUID())) {
            enterLava(player);
        } else if (!bathing) {
            BATHING.remove(player.getUUID());
        }
        if (bathing && player.tickCount % LAVA_SMOKE_TICKS == 0) {
            player.serverLevel().sendParticles(ParticleTypes.SMOKE, player.getX(), player.getY() + player.getBbHeight() * 0.6,
                    player.getZ(), 3, 0.25, 0.3, 0.25, 0.02);
        }

        if (player.tickCount % UPDATE_TICKS != 0) {
            return;
        }
        // No Evoluído a água não enferruja mais rápido
        boolean wet = player.isInWaterRainOrBubble() && !PainBar.isEvolved(player);
        double change = bathing ? LAVA_FILL_PER_SECOND : -DRAIN_PER_SECOND * (wet ? WET_DRAIN_MULTIPLIER : 1.0);
        setLubrication(player, lubrication(player) + change);
        if (wet) {
            player.displayClientMessage(Component.literal("Estar em contato com a água faz seu corpo enferrujar...")
                    .withStyle(ChatFormatting.WHITE), true);
        }
        updateRusted(player);
    }

    // Sem chamas no corpo nem a animação de quem está queimando (mods como o Not Enough Animations a mostram para quem
    // está pegando fogo). Vale nos dois lados: na lava o cliente também acende o fogo por conta própria, a cada tick.
    @SubscribeEvent
    public static void onFireTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.getRemainingFireTicks() > 0 && hasRustingBody(player)) {
            player.clearFire();
            if (!player.level().isClientSide) {
                player.setSharedFlagOnFire(false);
            }
        }
    }

    // O coração não é de metal: a Oxidação para de correr nele e o tempo que faltava fica guardado para o corpo
    private static void stashOxidation(ServerPlayer player) {
        MobEffectInstance oxidation = player.getEffect(PinoquioRegistry.OXIDATION);
        if (oxidation != null) {
            STASHED_OXIDATION.merge(player.getUUID(), oxidation.getDuration(), Math::max);
            player.removeEffect(PinoquioRegistry.OXIDATION);
        }
    }

    private static void restoreOxidation(ServerPlayer player) {
        Integer ticks = STASHED_OXIDATION.remove(player.getUUID());
        if (ticks != null && ticks > 0) {
            applyOwn(player, new MobEffectInstance(PinoquioRegistry.OXIDATION, ticks, 0));
        }
    }

    // Banho de lava: dentro de um bloco de lava ou de um caldeirão com lava
    private static boolean isBathing(ServerPlayer player) {
        return player.isInLava() || player.level().getBlockState(player.blockPosition()).is(Blocks.LAVA_CAULDRON);
    }

    // O metal enferrujado chia ao entrar na lava
    private static void enterLava(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        level.sendParticles(ParticleTypes.LARGE_SMOKE, player.getX(), player.getY() + 0.5, player.getZ(), 20, 0.35, 0.4, 0.35, 0.03);
        level.sendParticles(ParticleTypes.SMOKE, player.getX(), player.getY() + 0.5, player.getZ(), 20, 0.35, 0.4, 0.35, 0.05);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.LAVA_EXTINGUISH, SoundSource.PLAYERS, 1.0f, 0.8f);
    }

    // Zerada, Lentidão III e Fadiga de Mineração III; assim que a barra sobe de 0, elas somem
    private static void updateRusted(ServerPlayer player) {
        if (lubrication(player) > 0.0) {
            clearRusted(player);
            return;
        }
        RUSTED.add(player.getUUID());
        applyOwn(player, new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, RUSTED_EFFECT_TICKS, RUSTED_AMPLIFIER, false, false, true));
        applyOwn(player, new MobEffectInstance(MobEffects.DIG_SLOWDOWN, RUSTED_EFFECT_TICKS, RUSTED_AMPLIFIER, false, false, true));
    }

    private static void clearRusted(ServerPlayer player) {
        if (RUSTED.remove(player.getUUID())) {
            removeOwn(player, MobEffects.MOVEMENT_SLOWDOWN);
            removeOwn(player, MobEffects.DIG_SLOWDOWN);
        }
    }

    // Só tira o efeito se for o da ferrugem (mesmo nível): uma poção ou efeito mais forte de outra fonte fica
    private static void removeOwn(ServerPlayer player, Holder<MobEffect> effect) {
        MobEffectInstance current = player.getEffect(effect);
        if (current != null && current.getAmplifier() == RUSTED_AMPLIFIER) {
            player.removeEffect(effect);
        }
    }

    private static void applyOwn(ServerPlayer player, MobEffectInstance effect) {
        applyingOwn = true;
        try {
            player.addEffect(effect);
        } finally {
            applyingOwn = false;
        }
    }

    // ===== Poções =====

    // Beber: o NeoForge avisa o último tick de uso logo antes de a poção terminar de ser bebida (e fazer efeito)
    @SubscribeEvent
    public static void onUseTick(LivingEntityUseItemEvent.Tick event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getDuration() <= 1 && hasMetalBody(player)
                && event.getItem().has(DataComponents.POTION_CONTENTS)) {
            expose(player);
        }
    }

    @SubscribeEvent
    public static void onUseFinish(LivingEntityUseItemEvent.Finish event) {
        if (event.getEntity() instanceof ServerPlayer player && hasMetalBody(player)
                && event.getItem().has(DataComponents.POTION_CONTENTS)) {
            rust(player);
        }
    }

    // Arremessável (até a de água): o respingo pega quem estiver no mesmo alcance do vanilla. A persistente só cria a
    // nuvem, que cobra quando faz efeito (onEffectApplicable).
    @SubscribeEvent
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof ThrownPotion potion) || !(potion.level() instanceof ServerLevel level)
                || potion.getItem().is(Items.LINGERING_POTION)) {
            return;
        }
        AABB splash = potion.getBoundingBox().inflate(4.0, 2.0, 4.0);
        for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, splash,
                target -> hasMetalBody(target) && potion.distanceToSqr(target) < SPLASH_RADIUS_SQR)) {
            expose(player);
            rust(player);
        }
    }

    // Flecha com efeito: ela ainda fere, mas o efeito não pega. Dano Instantâneo de poção (de beber, arremessável ou da
    // nuvem) é anulado.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !hasMetalBody(player)) {
            return;
        }
        DamageSource source = event.getSource();
        Entity direct = source.getDirectEntity();
        if (direct instanceof AbstractArrow arrow && hasPotionEffects(arrow.getPickupItemStackOrigin())) {
            expose(player);
            rust(player);
            return;
        }
        boolean magic = source.is(DamageTypes.MAGIC) || source.is(DamageTypes.INDIRECT_MAGIC);
        if (magic && direct instanceof AreaEffectCloud) {
            rust(player);
            event.setCanceled(true);
        } else if (magic && isExposed(player)) {
            event.setCanceled(true);
        }
    }

    // Os efeitos da poção não pegam (os da nuvem persistente chegam com a própria nuvem como fonte)
    @SubscribeEvent
    public static void onEffectApplicable(MobEffectEvent.Applicable event) {
        if (applyingOwn || !(event.getEntity() instanceof ServerPlayer player) || !hasMetalBody(player)) {
            return;
        }
        boolean fromCloud = event.getEffectSource() instanceof AreaEffectCloud;
        if (fromCloud || isExposed(player)) {
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
            if (fromCloud) {
                rust(player);
            }
        }
    }

    // Cura Instantânea de poção também não pega
    @SubscribeEvent
    public static void onHeal(LivingHealEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && hasMetalBody(player) && isExposed(player)) {
            event.setCanceled(true);
        }
    }

    private static boolean hasPotionEffects(ItemStack stack) {
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        return contents != null && contents.hasEffects();
    }

    private static void expose(ServerPlayer player) {
        EXPOSED.put(player.getUUID(), player.level().getGameTime());
    }

    private static boolean isExposed(ServerPlayer player) {
        Long tick = EXPOSED.get(player.getUUID());
        return tick != null && tick == player.level().getGameTime();
    }

    // A poção oxida o metal: 20% da barra a menos e 5s de Oxidação (com a barra parada, petrificado, só a
    // poção é anulada)
    private static void rust(ServerPlayer player) {
        long now = player.level().getGameTime();
        Long last = LAST_RUST.put(player.getUUID(), now);
        if ((last != null && last == now) || ClockworkBody.state(player) != ClockworkBody.NORMAL) {
            return;
        }
        setLubrication(player, lubrication(player) - POTION_RUST);
        applyOwn(player, new MobEffectInstance(PinoquioRegistry.OXIDATION, OXIDATION_TICKS, 0));
        player.serverLevel().sendParticles(RUST_DUST, player.getX(), player.getY() + player.getBbHeight() * 0.5, player.getZ(),
                20, 0.3, 0.5, 0.3, 0.0);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRE_EXTINGUISH,
                SoundSource.PLAYERS, 0.6f, 1.6f);
        updateRusted(player);
    }

    // ===== Morte e saída =====

    // O corpo novo continua com a lubrificação de antes
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        AttributeInstance instance = event.getEntity().getAttribute(PinoquioRegistry.LUBRICATION);
        if (instance != null) {
            instance.setBaseValue(event.getOriginal().getAttributeBaseValue(PinoquioRegistry.LUBRICATION));
        }
        RUSTED.remove(event.getEntity().getUUID());
        BATHING.remove(event.getEntity().getUUID());
        STASHED_OXIDATION.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        RUSTED.remove(id);
        BATHING.remove(id);
        STASHED_OXIDATION.remove(id);
        EXPOSED.remove(id);
        LAST_RUST.remove(id);
    }
}
