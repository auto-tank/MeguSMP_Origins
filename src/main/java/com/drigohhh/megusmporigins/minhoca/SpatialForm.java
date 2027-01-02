package com.drigohhh.megusmporigins.minhoca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.combat.InCombat;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.minhoca.MinhocaRegistry;
import com.drigohhh.megusmporigins.skillclock.Cooldowns;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.Modifiers;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.Map;
import java.util.UUID;

// A forma Espacial: forte em casa, fraca fora dela. "Em casa" (empowered) é dentro do alcance de um catalisador dela
// (Catalysts) ou no meio de uma tempestade: trovejando, a céu aberto e num bioma onde chove ou neva.
// - Em casa: 30% mais rápida, voo livre (WormFlight.FREE) e, com o Instinto, um raio onde ela mira (até 48 blocos, 5
//   corações a até 3 blocos dele; recarga de 30s).
// - Fora: 40% mais lenta, sem correr (client/WormMotion) e só com o voo curto de 3s e 5 blocos (WormFlight.WEAK).
//   Sair de casa voando é cair; só se o catalisador foi quebrado ela desce flutuando (Queda Lenta, 10s).
// - Nível 5: acabada a tempestade, a força dela continua por 5 min (10 no nível 25), se ela não trocar de forma.
// - Nível 10: a armadura: meio coração de absorção a cada 15s, até 10 corações (cheios na hora ao escolher a forma, a
//   partir do nível 25).
// - Nível 20, no alcance do catalisador: nome escondido, +35% de velocidade e 35% menos dano.
// - Nível 25: lutando na tempestade, um raio cai no adversário a cada 6s.
// O que o alcance faz com os outros fica em CatalystDomain.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class SpatialForm {
    private static final ResourceLocation SPEED_ID = MeguSMPOrigins.id("worm_spatial_speed");
    private static final ResourceLocation HOME_SPEED_ID = MeguSMPOrigins.id("worm_spatial_home_speed");
    private static final ResourceLocation ABSORPTION_ID = MeguSMPOrigins.id("worm_spatial_absorption");

    private static final double STRONG_SPEED = 0.3;
    // Sem correr, o passo ainda é encurtado em 21% no cliente (WormMotion): juntos, -40%
    private static final double WEAK_SPEED = -0.24;
    private static final double HOME_SPEED = 0.35;
    private static final float HOME_SHIELD = 0.65f;
    private static final float MAX_ABSORPTION = 20.0f;
    private static final int ABSORPTION_TICKS = 15 * 20;
    private static final int SLOW_FALL_TICKS = 10 * 20;
    private static final double LIGHTNING_RANGE = 48.0;
    private static final double LIGHTNING_RADIUS = 3.0;
    private static final float LIGHTNING_DAMAGE = 10.0f;
    private static final int LIGHTNING_COOLDOWN_TICKS = 30 * 20;
    // O primeiro raio sozinho cai 2s depois de a luta começar; os outros, a cada 6s
    private static final int FIRST_STRIKE_TICKS = 2 * 20;
    private static final int STORM_STRIKE_TICKS = 6 * 20;
    private static final float STORM_STRIKE_DAMAGE = 6.0f;

    static final Cooldowns LIGHTNING_COOLDOWN = new Cooldowns();

    private static final class State {
        boolean home;
        boolean wasStorm;
        // Pegou esta tempestade na forma: quando ela acabar, a força continua
        boolean touchedStorm;
        long stormUntil;
        boolean strong;
        long nextStrike;
    }

    private static final Map<UUID, State> STATES = PlayerMemory.untilLogout();

    private SpatialForm() {}

    private static State state(ServerPlayer player) {
        return STATES.computeIfAbsent(player.getUUID(), id -> new State());
    }

    // Como o Condutividade, mas só onde a tempestade cai mesmo: num deserto não
    private static boolean inStorm(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BlockPos pos = player.blockPosition();
        return level.isThundering() && level.canSeeSky(pos)
                && level.getBiome(pos).value().getPrecipitationAt(pos) != Biome.Precipitation.NONE;
    }

    static boolean atHome(ServerPlayer player) {
        State state = STATES.get(player.getUUID());
        return state != null && state.home;
    }

    static void tick(ServerPlayer player, int stage, long now) {
        State state = state(player);
        if (player.tickCount % 5 == 0 || !state.strong) {
            state.home = Catalysts.inOwnRange(player);
        }
        boolean storm = inStorm(player);
        boolean thundering = player.serverLevel().isThundering();
        if (storm) {
            state.touchedStorm = true;
        }
        if (!thundering && state.wasStorm && state.touchedStorm && stage >= 1) {
            state.stormUntil = now + (stage >= 5 ? 10 : 5) * 60 * 20L;
            player.displayClientMessage(Component.translatable("message.megusmp_origins.worm.storm_lingers",
                    stage >= 5 ? 10 : 5).withColor(WormForm.SPATIAL.color), true);
        }
        if (!thundering) {
            state.touchedStorm = false;
        }
        state.wasStorm = thundering;

        boolean strong = state.home || storm || now < state.stormUntil;
        if (strong != state.strong) {
            state.strong = strong;
            player.displayClientMessage(Component.translatable(strong ? "message.megusmp_origins.worm.spatial_strong"
                    : "message.megusmp_origins.worm.spatial_weak").withColor(WormForm.SPATIAL.color), true);
        }
        CosmicWorm.setPower(player, strong ? 1 : 0);
        Modifiers.set(player, Attributes.MOVEMENT_SPEED, SPEED_ID, strong ? STRONG_SPEED : WEAK_SPEED,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        boolean blessed = state.home && stage >= 4;
        Modifiers.setOrRemove(player, Attributes.MOVEMENT_SPEED, HOME_SPEED_ID, blessed ? HOME_SPEED : 0,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        CosmicWorm.setNameless(player, blessed);
        if (!strong && player.isSprinting()) {
            player.setSprinting(false);
        }
        WormFlight.tick(player, now);

        Modifiers.setOrRemove(player, Attributes.MAX_ABSORPTION, ABSORPTION_ID, stage >= 2 ? MAX_ABSORPTION : 0,
                AttributeModifier.Operation.ADD_VALUE);
        if (stage >= 2 && player.tickCount % ABSORPTION_TICKS == 0 && player.getAbsorptionAmount() < MAX_ABSORPTION) {
            player.setAbsorptionAmount(Math.min(MAX_ABSORPTION, player.getAbsorptionAmount() + 1.0f));
        }
        if (stage < 5 || !storm || !InCombat.isInCombat(player)) {
            state.nextStrike = now + FIRST_STRIKE_TICKS;
        } else if (now >= state.nextStrike && strikeOpponent(player)) {
            state.nextStrike = now + STORM_STRIKE_TICKS;
        }
    }

    static void onChosen(ServerPlayer player, int stage) {
        if (stage >= 5) {
            Modifiers.set(player, Attributes.MAX_ABSORPTION, ABSORPTION_ID, MAX_ABSORPTION, AttributeModifier.Operation.ADD_VALUE);
            player.setAbsorptionAmount(Math.max(player.getAbsorptionAmount(), MAX_ABSORPTION));
        }
    }

    static void leave(ServerPlayer player) {
        STATES.remove(player.getUUID());
        WormFlight.leave(player);
        Modifiers.remove(player, Attributes.MOVEMENT_SPEED, SPEED_ID);
        Modifiers.remove(player, Attributes.MOVEMENT_SPEED, HOME_SPEED_ID);
        // Sem o máximo, o próprio jogo tira a absorção que passou dele
        Modifiers.remove(player, Attributes.MAX_ABSORPTION, ABSORPTION_ID);
    }

    // Quebraram o catalisador em que ela se apoiava: cai flutuando
    static void onCatalystBroken(ServerPlayer player) {
        State state = STATES.get(player.getUUID());
        if (state == null || !state.home || Catalysts.inOwnRange(player)) {
            return;
        }
        state.home = false;
        if (!player.onGround()) {
            player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, SLOW_FALL_TICKS, 0, true, false, true));
        }
    }

    // ===== O raio =====

    static void instinct(ServerPlayer player) {
        State state = state(player);
        if (!state.strong) {
            WormFlight.toggle(player);
            return;
        }
        long left = LIGHTNING_COOLDOWN.remaining(player);
        if (left > 0) {
            player.displayClientMessage(Component.translatable("message.megusmp_origins.worm.lightning_cooldown",
                    (left + 19) / 20).withStyle(ChatFormatting.GRAY), true);
            return;
        }
        LIGHTNING_COOLDOWN.start(player, LIGHTNING_COOLDOWN_TICKS);
        strike(player, aimed(player), LIGHTNING_DAMAGE, true);
    }

    private static Vec3 aimed(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getViewVector(1.0f).scale(LIGHTNING_RANGE));
        HitResult block = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        end = block.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end,
                new AABB(eye, end).inflate(1.0), entity -> entity instanceof LivingEntity living
                        && MediadorAllies.isHarmableFoe(player, living), eye.distanceToSqr(end));
        return hit != null ? hit.getEntity().position() : end;
    }

    // O raio em si é só o clarão (não põe fogo nem transforma bicho); o dano é dado aqui, poupando os aliados
    private static void strike(ServerPlayer player, Vec3 at, float damage, boolean ownSound) {
        ServerLevel level = player.serverLevel();
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt != null) {
            bolt.moveTo(at);
            bolt.setVisualOnly(true);
            bolt.setSilent(ownSound);
            level.addFreshEntity(bolt);
        }
        if (ownSound) {
            level.playSound(null, at.x, at.y, at.z, MinhocaRegistry.LIGHTNING.get(), SoundSource.PLAYERS, 3.0f, 1.0f);
        }
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(LIGHTNING_RADIUS),
                living -> living.distanceToSqr(at) <= LIGHTNING_RADIUS * LIGHTNING_RADIUS
                        && MediadorAllies.isHarmableFoe(player, living))) {
            target.hurt(level.damageSources().source(DamageTypes.LIGHTNING_BOLT, player), damage);
        }
    }

    private static boolean strikeOpponent(ServerPlayer player) {
        LivingEntity opponent = player.getLastHurtByMob() != null ? player.getLastHurtByMob() : player.getLastHurtMob();
        if (opponent == null || opponent.level() != player.level() || opponent.distanceToSqr(player) > LIGHTNING_RANGE * LIGHTNING_RANGE
                || !MediadorAllies.isHarmableFoe(player, opponent) || !player.level().canSeeSky(opponent.blockPosition())) {
            return false;
        }
        strike(player, opponent.position(), STORM_STRIKE_DAMAGE, false);
        return true;
    }

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && atHome(player) && WormStage.of(player) >= 4) {
            event.setAmount(event.getAmount() * HOME_SHIELD);
        }
    }

    public static void syncClock(ServerPlayer player) {
        SkillClocks.sync(player, SkillClock.WORM_LIGHTNING, CosmicWorm.isForm(player, WormForm.SPATIAL), 0L, 0, 0L, 0,
                LIGHTNING_COOLDOWN.end(player), LIGHTNING_COOLDOWN_TICKS);
    }
}
