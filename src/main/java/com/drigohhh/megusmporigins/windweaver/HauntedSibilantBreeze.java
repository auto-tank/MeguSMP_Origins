package com.drigohhh.megusmporigins.windweaver;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.dwemer.ForgeImpact;
import com.drigohhh.megusmporigins.registry.windweaver.WindweaverRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

// Haunted Sibilant Breeze: o poder do NeoOrigins só roda /megusmp_origins_haunted_breeze (a recarga de 30s fica aqui). O
// Windweaver canaliza por 2s enquanto os ventos dos quatro cantos se reúnem nele, e depois eles sopram por 5s num
// círculo de 5 blocos ao redor dele (acompanhando-o): quem está dentro é empurrado para fora e, a cada 1s em que o vento
// o pega, leva 2 de dano e Lentidão II por 2s. Ao fim, o Windweaver fica exausto: Lentidão II e Fraqueza II por 3s.
// - Conta a borda da criatura mais perto dele, então criaturas grandes são pegas pela beirada.
// - O vento não atravessa paredes, e não pega aliados de time, os pets dele, suportes de armadura nem quem está no
//   criativo (mesmo filtro do Impacto de Forja).
// - Se ele morrer ou sair do jogo no meio, a habilidade acaba sem a exaustão.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class HauntedSibilantBreeze {
    private static final int CHANNEL_TICKS = 2 * 20;
    private static final int WIND_TICKS = 5 * 20;
    private static final double RANGE = 5.0;
    // Altura em relação aos pés do Windweaver em que o vento ainda pega alguém
    private static final double MIN_HEIGHT = -1.5;
    private static final double MAX_HEIGHT = 2.5;
    // Velocidade (blocos por tick) com que o vento leva os alvos para fora do círculo
    private static final double PUSH_SPEED = 0.6;
    private static final int HIT_INTERVAL = 20;
    private static final float DAMAGE = 2.0f;
    private static final int SLOWNESS_TICKS = 2 * 20;
    private static final int SLOWNESS_AMPLIFIER = 1;
    private static final int EXHAUSTION_TICKS = 3 * 20;
    private static final int EXHAUSTION_AMPLIFIER = 1;

    private static final int COOLDOWN_TICKS = 30 * 20;

    // Habilidades em andamento, por jogador (só no servidor)
    private static final Map<UUID, Breeze> ACTIVE = new HashMap<>();
    // Para o relógio: quando acaba a exaustão de cada um (só no servidor)
    private static final Map<UUID, Long> EXHAUSTED_UNTIL = new HashMap<>();

    private HauntedSibilantBreeze() {}

    private static final class Breeze {
        int age;
        // Tick (em age) do último acerto em cada alvo
        final Map<UUID, Integer> lastHit = new HashMap<>();
    }

    // Chamado pelo poder da Haunted Sibilant Breeze no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_haunted_breeze")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    cast(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    // A recarga de 30s é do MeguSMP Origins (cooldown_ticks 0 no JSON, para o ícone do NeoOrigins não aparecer no meio da tela):
    // conta do uso, como antes, e fica salva com o jogador (WindweaverRegistry.BREEZE_USED)
    private static void cast(ServerPlayer player) {
        if (ACTIVE.containsKey(player.getUUID()) || !SkillClocks.freshPress(player, SkillClock.HAUNTED_BREEZE)
                || SkillClocks.refuseIfCooling(player, player.getData(WindweaverRegistry.BREEZE_USED), COOLDOWN_TICKS,
                "Haunted Sibilant Breeze")) {
            return;
        }
        ACTIVE.put(player.getUUID(), new Breeze());
        player.setData(WindweaverRegistry.BREEZE_USED, player.level().getGameTime());
        play(player, SoundEvents.BREEZE_INHALE, 1.0f, 0.8f);
    }

    public static boolean isWindweaver(Player player) {
        return player.getAttributeValue(WindweaverRegistry.WINDWEAVER) > 0;
    }

    // O relógio acima da fome: a canalização e o vento em laranja, a exaustão em vermelho e o resto dos 30s em cinza
    @SubscribeEvent
    public static void onClockTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean windweaver = isWindweaver(player);
        long used = 0L;
        if (player.hasData(WindweaverRegistry.BREEZE_USED)) {
            // O relógio do mundo pode ter voltado: o uso nunca fica no futuro
            SkillClocks.clampStoredTime(player, WindweaverRegistry.BREEZE_USED, 0);
            used = player.getData(WindweaverRegistry.BREEZE_USED);
        }
        long now = player.level().getGameTime();
        Breeze breeze = ACTIVE.get(player.getUUID());
        long activeEnd = breeze != null ? now + Math.max(1, CHANNEL_TICKS + WIND_TICKS - breeze.age) : 0L;
        Long exhausted = EXHAUSTED_UNTIL.get(player.getUUID());
        long priceEnd = exhausted != null && exhausted > now ? exhausted : 0L;
        SkillClocks.sync(player, SkillClock.HAUNTED_BREEZE, windweaver, activeEnd, CHANNEL_TICKS + WIND_TICKS,
                priceEnd, EXHAUSTION_TICKS, used == 0L ? 0L : used + COOLDOWN_TICKS,
                COOLDOWN_TICKS - CHANNEL_TICKS - WIND_TICKS - EXHAUSTION_TICKS);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (Iterator<Map.Entry<UUID, Breeze>> it = ACTIVE.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Breeze> entry = it.next();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null || player.isDeadOrDying()) {
                it.remove();
                continue;
            }
            Breeze breeze = entry.getValue();
            if (breeze.age < CHANNEL_TICKS) {
                channel(player, breeze.age);
            } else if (breeze.age < CHANNEL_TICKS + WIND_TICKS) {
                blow(player, breeze, breeze.age - CHANNEL_TICKS);
            } else {
                exhaust(player);
                it.remove();
                continue;
            }
            breeze.age++;
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        ACTIVE.remove(event.getEntity().getUUID());
        EXHAUSTED_UNTIL.remove(event.getEntity().getUUID());
    }

    // Os ventos dos quatro cantos vêm girando da borda do círculo até o Windweaver
    private static void channel(ServerPlayer player, int tick) {
        ServerLevel level = player.serverLevel();
        Vec3 origin = player.position();
        if (tick == CHANNEL_TICKS / 2) {
            play(player, SoundEvents.BREEZE_CHARGE, 1.0f, 0.8f);
        }
        double distance = RANGE * (1.0 - (double) tick / CHANNEL_TICKS);
        for (int corner = 0; corner < 4; corner++) {
            Vec3 direction = Vec3.directionFromRotation(0.0f, corner * 90.0f + tick * 6.0f);
            double x = origin.x + direction.x * distance;
            double z = origin.z + direction.z * distance;
            level.sendParticles(ParticleTypes.CLOUD, x, origin.y + 1.0, z, 2, 0.15, 0.3, 0.15, 0.01);
            if (tick % 4 == 0) {
                level.sendParticles(ParticleTypes.SMALL_GUST, x, origin.y + 1.0, z, 1, 0.0, 0.0, 0.0, 0.0);
            }
        }
    }

    private static void blow(ServerPlayer player, Breeze breeze, int tick) {
        ServerLevel level = player.serverLevel();
        Vec3 origin = player.position();
        if (tick == 0) {
            play(player, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1.0f, 0.8f);
            level.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, origin.x, origin.y + 0.5, origin.z,
                    1, 0.0, 0.0, 0.0, 0.0);
        }
        if (tick % 20 == 0) {
            play(player, SoundEvents.BREEZE_WHIRL, 1.0f, 0.7f);
        }
        whirl(level, origin, tick);

        AABB area = player.getBoundingBox().inflate(RANGE, MAX_HEIGHT, RANGE);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area,
                entity -> ForgeImpact.canHit(player, entity))) {
            if (!inRange(origin, target) || !player.hasLineOfSight(target)) {
                continue;
            }
            push(origin, target);
            Integer last = breeze.lastHit.get(target.getUUID());
            if (last == null || breeze.age - last >= HIT_INTERVAL) {
                breeze.lastHit.put(target.getUUID(), breeze.age);
                target.hurt(player.damageSources().playerAttack(player), DAMAGE);
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SLOWNESS_TICKS, SLOWNESS_AMPLIFIER),
                        player);
                level.sendParticles(ParticleTypes.SMALL_GUST, target.getX(), target.getY(0.5), target.getZ(),
                        2, 0.2, 0.3, 0.2, 0.0);
            }
        }
    }

    private static void exhaust(ServerPlayer player) {
        play(player, SoundEvents.BREEZE_LAND, 0.8f, 0.6f);
        player.serverLevel().sendParticles(ParticleTypes.POOF, player.getX(), player.getY() + 0.2, player.getZ(),
                12, 0.6, 0.1, 0.6, 0.02);
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, EXHAUSTION_TICKS, EXHAUSTION_AMPLIFIER));
        player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, EXHAUSTION_TICKS, EXHAUSTION_AMPLIFIER));
        EXHAUSTED_UNTIL.put(player.getUUID(), player.level().getGameTime() + EXHAUSTION_TICKS);
    }

    private static boolean inRange(Vec3 origin, LivingEntity target) {
        AABB box = target.getBoundingBox();
        if (box.maxY < origin.y + MIN_HEIGHT || box.minY > origin.y + MAX_HEIGHT) {
            return false;
        }
        // O ponto da caixa da criatura mais perto dos pés do Windweaver, no plano do chão
        double dx = Mth.clamp(origin.x, box.minX, box.maxX) - origin.x;
        double dz = Mth.clamp(origin.z, box.minZ, box.maxZ) - origin.z;
        return dx * dx + dz * dz <= RANGE * RANGE;
    }

    // Leva o alvo para fora do círculo, a partir do centro do Windweaver, sem frear quem já está indo mais rápido
    private static void push(Vec3 origin, LivingEntity target) {
        double dx = target.getX() - origin.x;
        double dz = target.getZ() - origin.z;
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length < 1.0e-4) {
            float angle = target.getRandom().nextFloat() * Mth.TWO_PI;
            dx = Mth.cos(angle);
            dz = Mth.sin(angle);
        } else {
            dx /= length;
            dz /= length;
        }
        Vec3 motion = target.getDeltaMovement();
        double outward = motion.x * dx + motion.z * dz;
        if (outward < PUSH_SPEED) {
            double boost = PUSH_SPEED - outward;
            target.setDeltaMovement(motion.add(dx * boost, 0.0, dz * boost));
            target.hurtMarked = true;
        }
    }

    // Os quatro ventos giram ao redor do Windweaver, arrastando os destroços do chão
    private static void whirl(ServerLevel level, Vec3 origin, int tick) {
        for (int corner = 0; corner < 4; corner++) {
            for (double distance = 1.5; distance <= RANGE; distance += 1.5) {
                Vec3 direction = Vec3.directionFromRotation(0.0f, corner * 90.0f + tick * 12.0f + (float) distance * 20.0f);
                level.sendParticles(ParticleTypes.CLOUD, origin.x + direction.x * distance, origin.y + 0.4,
                        origin.z + direction.z * distance, 1, 0.1, 0.3, 0.1, 0.01);
            }
        }
        if (tick % 2 == 0) {
            RandomSource random = level.getRandom();
            float angle = random.nextFloat() * Mth.TWO_PI;
            double distance = 1.0 + random.nextDouble() * (RANGE - 1.0);
            double x = origin.x + Mth.cos(angle) * distance;
            double z = origin.z + Mth.sin(angle) * distance;
            level.sendParticles(ParticleTypes.SMALL_GUST, x, origin.y + 0.5 + random.nextDouble(), z,
                    1, 0.0, 0.0, 0.0, 0.0);
            BlockState ground = level.getBlockState(BlockPos.containing(x, origin.y - 0.2, z));
            if (!ground.isAir()) {
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), x, origin.y + 0.3, z,
                        4, 0.2, 0.2, 0.2, 0.15);
            }
        }
    }

    private static void play(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS,
                volume, pitch);
    }
}
