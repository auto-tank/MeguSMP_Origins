package com.drigohhh.megusmporigins.fragmentodragao;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.fragmentodragao.PurpleFireballEntity;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.registry.fragmentodragao.FragmentoDragaoRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Hálito Púrpura Flamejante (skill 2 do Fragmento de Dragão; o poder do NeoOrigins só roda /megusmp_origins_purple_breath). Pontos
// violetas deslizam para a boca enquanto a tecla está segura (o fôlego, até MAX_CHARGE_TICKS); ao soltar, sai:
// - apertou e soltou (menos de SNEEZE_MAX_TICKS): um espirro, uma baforada roxa de SNEEZE_RANGE blocos que dá meio
//   coração e um empurrãozinho;
// - segurou até FIREBALL_MAX_TICKS (1s): a bola de fogo roxa (PurpleFireballEntity);
// - segurou mais: o lança-chamas, um sopro de FLAME_RANGE blocos que dura o mesmo tempo em que a tecla ficou segura (até
//   10s, quando ele sai sozinho). A cada FLAME_INTERVAL, quem está no cone (e não atrás de um bloco) leva FLAME_DAMAGE e
//   pega fogo por FLAME_FIRE_SECONDS.
// As chamas são roxas e mágicas: a armadura protege, mas elas não põem fogo em blocos. Nunca acertam os aliados (FTB
// Teams) nem quem você não pode ferir. A recarga muda com o que saiu: SNEEZE_COOLDOWN, FIREBALL_COOLDOWN ou
// FLAMES_COOLDOWN depois que as chamas acabam. O relógio do frasco de bafo do dragão acima da fome mostra as chamas e
// depois a recarga (SkillClock.PURPLE_BREATH); a barra embaixo da mira mostra o fôlego (DragonFragmentClient).
// Morrer, sair do jogo, trocar de dimensão ou deixar de ser a origem perde o fôlego e apaga as chamas.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class PurpleBreath {
    public static final int SNEEZE_MAX_TICKS = 6;
    public static final int FIREBALL_MAX_TICKS = 20;
    public static final int MAX_CHARGE_TICKS = 10 * 20;
    private static final int SNEEZE_COOLDOWN = 3 * 20;
    private static final int FIREBALL_COOLDOWN = 8 * 20;
    public static final int FLAMES_COOLDOWN = 20 * 20;

    private static final double SNEEZE_RANGE = 2.5;
    private static final float SNEEZE_DAMAGE = 1.0f;
    private static final double SNEEZE_PUSH = 0.4;

    public static final double FLAME_RANGE = 8.0;
    // O cone: o raio na boca e quanto ele abre por bloco (com 8 blocos, uns 2,1 blocos de raio)
    private static final double FLAME_BASE_RADIUS = 0.5;
    private static final double FLAME_SPREAD = 0.2;
    private static final int FLAME_INTERVAL = 10;
    private static final float FLAME_DAMAGE = 2.0f;
    private static final int FLAME_FIRE_SECONDS = 3;
    // As partículas: a velocidade (o bafo do dragão perde 4% por tick, então chega a uns 8 blocos) e quantas por tick
    private static final double PARTICLE_SPEED = 0.33;
    private static final double PARTICLE_JITTER = 0.06;
    private static final int PARTICLES_PER_TICK = 6;

    private record Flames(long startedAt, long endsAt, int duration) {}

    // Só no servidor: quem está puxando o fôlego (o gameTime do começo) e quem está soltando as chamas
    private static final Map<UUID, Long> INHALING = new HashMap<>();
    private static final Map<UUID, Flames> FLAMES = new HashMap<>();

    private PurpleBreath() {}

    public static boolean isInhaling(ServerPlayer player) {
        return INHALING.containsKey(player.getUUID());
    }

    public static boolean isBreathing(ServerPlayer player) {
        return FLAMES.containsKey(player.getUUID());
    }

    // ===== A tecla =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_purple_breath")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    press(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void press(ServerPlayer player) {
        if (!DragonFragment.isFragment(player) || player.isSpectator() || player.isDeadOrDying()
                || !SkillClocks.freshPress(player, SkillClock.PURPLE_BREATH)
                || isInhaling(player) || isBreathing(player)) {
            return;
        }
        if (SkillClocks.refuseIfCooling(player, player.getData(FragmentoDragaoRegistry.BREATH_COOLDOWN_END), 0,
                "Hálito Púrpura Flamejante")) {
            return;
        }
        // Já solta (um toque rápido): espirro na hora
        if (!SkillKeyPayload.isHeld(player)) {
            sneeze(player);
            return;
        }
        INHALING.put(player.getUUID(), player.level().getGameTime());
        // A inspiração funda demais para um corpo tão pequeno
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_INHALE,
                SoundSource.PLAYERS, 1.0f, 0.8f);
    }

    // ===== O fôlego =====

    // As cargas saem quando a tecla é solta (ou sozinhas, com 10s)
    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (INHALING.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        for (Map.Entry<UUID, Long> entry : List.copyOf(INHALING.entrySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || !player.isAlive() || !DragonFragment.isFragment(player)) {
                INHALING.remove(entry.getKey());
                continue;
            }
            int held = (int) (player.level().getGameTime() - entry.getValue());
            if (!SkillKeyPayload.isHeld(player) || held >= MAX_CHARGE_TICKS) {
                INHALING.remove(entry.getKey());
                release(player, held);
            } else {
                inhaleParticles(player);
            }
        }
    }

    private static void release(ServerPlayer player, int held) {
        if (held < SNEEZE_MAX_TICKS) {
            sneeze(player);
        } else if (held <= FIREBALL_MAX_TICKS) {
            fireball(player);
        } else {
            startFlames(player, Math.min(held, MAX_CHARGE_TICKS));
        }
    }

    // Pontinhos violetas deslizando para a boca (a partícula de portal anda do ponto sorteado até onde nasceu)
    private static void inhaleParticles(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 mouth = DragonFragment.mouth(player);
        RandomSource random = player.getRandom();
        ParticleBatch batch = new ParticleBatch(level);
        for (int i = 0; i < 3; i++) {
            Vec3 from = new Vec3(random.nextGaussian(), random.nextGaussian() * 0.6, random.nextGaussian())
                    .normalize().scale(1.2 + random.nextDouble() * 0.8);
            batch.add(ParticleTypes.PORTAL, mouth.x, mouth.y, mouth.z, 0, from.x, from.y, from.z, 1.0);
        }
        batch.send();
    }

    // ===== O espirro =====

    private static void sneeze(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 mouth = DragonFragment.mouth(player);
        Vec3 look = player.getLookAngle();
        Vec3 puff = mouth.add(look.scale(0.8));
        level.sendParticles(ParticleTypes.DRAGON_BREATH, puff.x, puff.y, puff.z, 18, 0.25, 0.2, 0.25, 0.03);
        level.sendParticles(ParticleTypes.SMOKE, puff.x, puff.y, puff.z, 6, 0.15, 0.1, 0.15, 0.02);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), FragmentoDragaoRegistry.SNEEZE.get(),
                SoundSource.PLAYERS, 1.0f, 1.0f);
        DamageSource source = DragonFragment.damage(level, FragmentoDragaoRegistry.PURPLE_FLAME, player, player);
        for (LivingEntity target : inCone(player, mouth, look, SNEEZE_RANGE)) {
            target.hurt(source, SNEEZE_DAMAGE);
            target.knockback(SNEEZE_PUSH, -look.x, -look.z);
            target.hurtMarked = true;
        }
        player.setData(FragmentoDragaoRegistry.BREATH_COOLDOWN_END, level.getGameTime() + SNEEZE_COOLDOWN);
    }

    // ===== A bola de fogo =====

    private static void fireball(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 look = player.getLookAngle();
        // A caixa da bola tem 0,5 de altura: o centro sai da boca
        Vec3 from = DragonFragment.mouth(player).subtract(0.0, 0.25, 0.0);
        level.addFreshEntity(new PurpleFireballEntity(player, from, look));
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDER_DRAGON_SHOOT,
                SoundSource.PLAYERS, 0.8f, 1.6f);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLAZE_SHOOT,
                SoundSource.PLAYERS, 0.6f, 0.8f);
        player.setData(FragmentoDragaoRegistry.BREATH_COOLDOWN_END, level.getGameTime() + FIREBALL_COOLDOWN);
    }

    // ===== O lança-chamas =====

    private static void startFlames(ServerPlayer player, int duration) {
        long now = player.level().getGameTime();
        FLAMES.put(player.getUUID(), new Flames(now, now + duration, duration));
        // Já salva a recarga de quem vai até o fim (se sair do jogo no meio, ela continua valendo)
        player.setData(FragmentoDragaoRegistry.BREATH_COOLDOWN_END, now + duration + FLAMES_COOLDOWN);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDER_DRAGON_GROWL,
                SoundSource.PLAYERS, 0.5f, 1.8f);
    }

    // As chamas acabaram (o tempo ou uma interrupção): a recarga conta a partir de agora
    private static void stopFlames(ServerPlayer player) {
        if (FLAMES.remove(player.getUUID()) != null) {
            player.setData(FragmentoDragaoRegistry.BREATH_COOLDOWN_END, player.level().getGameTime() + FLAMES_COOLDOWN);
        }
    }

    private static void tickFlames(ServerPlayer player, Flames flames, long now) {
        ServerLevel level = player.serverLevel();
        Vec3 mouth = DragonFragment.mouth(player);
        Vec3 look = player.getLookAngle();
        RandomSource random = player.getRandom();
        ParticleBatch batch = new ParticleBatch(level);
        for (int i = 0; i < PARTICLES_PER_TICK; i++) {
            double speed = PARTICLE_SPEED * (0.9 + random.nextDouble() * 0.2);
            Vec3 velocity = look.scale(speed).add(random.nextGaussian() * PARTICLE_JITTER,
                    random.nextGaussian() * PARTICLE_JITTER, random.nextGaussian() * PARTICLE_JITTER);
            batch.add(ParticleTypes.DRAGON_BREATH, mouth.x, mouth.y, mouth.z, 0,
                    velocity.x, velocity.y, velocity.z, 1.0);
        }
        batch.send();
        long elapsed = now - flames.startedAt();
        if (elapsed % 4 == 0) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLAZE_BURN,
                    SoundSource.PLAYERS, 0.7f, 0.6f + random.nextFloat() * 0.2f);
        }
        if (elapsed % FLAME_INTERVAL == 0) {
            DamageSource source = DragonFragment.damage(level, FragmentoDragaoRegistry.PURPLE_FLAME, player, player);
            for (LivingEntity target : inCone(player, mouth, look, FLAME_RANGE)) {
                target.hurt(source, FLAME_DAMAGE);
                target.igniteForSeconds(FLAME_FIRE_SECONDS);
            }
        }
    }

    // Quem está no cone à frente da boca até "range" blocos, sem bloco no caminho
    private static List<LivingEntity> inCone(ServerPlayer player, Vec3 mouth, Vec3 look, double range) {
        double endRadius = FLAME_BASE_RADIUS + range * FLAME_SPREAD;
        AABB area = new AABB(mouth, mouth.add(look.scale(range))).inflate(endRadius + 1.0);
        return player.level().getEntitiesOfClass(LivingEntity.class, area, target -> {
            if (!MediadorAllies.isHarmableFoe(player, target)) {
                return false;
            }
            Vec3 center = target.getBoundingBox().getCenter();
            Vec3 toTarget = center.subtract(mouth);
            double along = toTarget.dot(look);
            double halfWidth = target.getBbWidth() / 2.0;
            if (along < -halfWidth || along > range + halfWidth) {
                return false;
            }
            double offAxis = toTarget.subtract(look.scale(along)).length();
            if (offAxis > FLAME_BASE_RADIUS + Math.max(0.0, along) * FLAME_SPREAD + halfWidth) {
                return false;
            }
            return player.level().clip(new ClipContext(mouth, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                    player)).getType() == HitResult.Type.MISS;
        });
    }

    // ===== A cada tick: as chamas e o relógio =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        long now = player.level().getGameTime();
        boolean origin = DragonFragment.isFragment(player);
        Flames flames = FLAMES.get(player.getUUID());
        if (flames != null && (now >= flames.endsAt() || !origin || !player.isAlive())) {
            stopFlames(player);
            flames = null;
        }
        if (flames != null) {
            tickFlames(player, flames, now);
        }
        SkillClocks.sync(player, SkillClock.PURPLE_BREATH, origin,
                flames == null ? 0L : flames.endsAt(), flames == null ? 0 : flames.duration(), 0L, 0,
                flames != null ? 0L : player.getData(FragmentoDragaoRegistry.BREATH_COOLDOWN_END), 0);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            INHALING.remove(player.getUUID());
            stopFlames(player);
        }
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            INHALING.remove(player.getUUID());
            stopFlames(player);
        }
    }

    // A recarga é salva depois deste evento
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            INHALING.remove(player.getUUID());
            stopFlames(player);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        INHALING.clear();
        FLAMES.clear();
    }
}
