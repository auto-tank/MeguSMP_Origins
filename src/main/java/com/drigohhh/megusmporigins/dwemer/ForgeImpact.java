package com.drigohhh.megusmporigins.dwemer;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.dwemer.DwemerRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// Impacto de Forja: o poder do NeoOrigins só roda /megusmp_origins_forge_impact (a recarga de 15s fica aqui). O Dwemer golpeia o
// chão e a onda de choque corre num cone de 90° à frente dele, até 4 blocos: quem ela pega leva 2 corações de dano e
// fica com Lentidão II por 2s.
// - A onda segue para onde ele está virado, sem contar a inclinação da cabeça: ela corre pelo chão.
// - Conta a borda da criatura mais perto dele, então criaturas grandes são pegas pela beirada.
// - Quem está colado nele (a menos de 1 bloco) é pego de qualquer lado.
// - A onda não atravessa paredes, e não pega aliados de time, os pets dele, suportes de armadura nem quem está no
//   criativo.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class ForgeImpact {
    private static final double RANGE = 4.0;
    private static final double HALF_ANGLE = 45.0;
    private static final double HALF_ANGLE_COS = Math.cos(Math.toRadians(HALF_ANGLE));
    private static final double POINT_BLANK = 1.0;
    // Altura em relação aos pés do Dwemer em que a onda ainda pega alguém
    private static final double MIN_HEIGHT = -1.5;
    private static final double MAX_HEIGHT = 2.0;
    private static final float DAMAGE = 4.0f;
    private static final int SLOWNESS_TICKS = 2 * 20;
    private static final int SLOWNESS_AMPLIFIER = 1;

    private static final int COOLDOWN_TICKS = 15 * 20;

    private ForgeImpact() {}

    // Dwemer: a marca da passiva Senhor das Profundezas (só ele tem)
    public static boolean isDwemer(Player player) {
        return player.getAttributeValue(DwemerRegistry.LORD_OF_THE_DEPTHS) > 0;
    }

    // O relógio acima da fome: só os 15s de recarga, em cinza, desde o uso (o golpe é instantâneo)
    @SubscribeEvent
    public static void onClockTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        long used = 0L;
        if (player.hasData(DwemerRegistry.FORGE_IMPACT_USED)) {
            // O relógio do mundo pode ter voltado: o uso nunca fica no futuro
            SkillClocks.clampStoredTime(player, DwemerRegistry.FORGE_IMPACT_USED, 0);
            used = player.getData(DwemerRegistry.FORGE_IMPACT_USED);
        }
        SkillClocks.sync(player, SkillClock.FORGE_IMPACT, isDwemer(player), 0L, 0, 0L, 0,
                used == 0L ? 0L : used + COOLDOWN_TICKS, COOLDOWN_TICKS);
    }

    // Chamado pelo poder do Impacto de Forja no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_forge_impact")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    cast(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    // A recarga de 15s é do MeguSMP Origins (cooldown_ticks 0 no JSON, para o ícone do NeoOrigins não aparecer no meio da tela):
    // conta do uso, como antes, e fica salva com o jogador (DwemerRegistry.FORGE_IMPACT_USED)
    private static void cast(ServerPlayer player) {
        if (!SkillClocks.freshPress(player, SkillClock.FORGE_IMPACT)
                || SkillClocks.refuseIfCooling(player, player.getData(DwemerRegistry.FORGE_IMPACT_USED), COOLDOWN_TICKS,
                "Impacto de Forja")) {
            return;
        }
        player.setData(DwemerRegistry.FORGE_IMPACT_USED, player.level().getGameTime());
        ServerLevel level = player.serverLevel();
        Vec3 origin = player.position();
        Vec3 forward = Vec3.directionFromRotation(0.0f, player.getYRot());

        player.swing(InteractionHand.MAIN_HAND, true);
        shockwave(level, player, origin);

        AABB area = player.getBoundingBox().inflate(RANGE, MAX_HEIGHT, RANGE);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area, entity -> canHit(player, entity))) {
            if (inCone(origin, forward, target) && player.hasLineOfSight(target)
                    && target.hurt(player.damageSources().playerAttack(player), DAMAGE)) {
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SLOWNESS_TICKS, SLOWNESS_AMPLIFIER),
                        player);
            }
        }
    }

    // Também usado pela Haunted Sibilant Breeze do Windweaver
    public static boolean canHit(ServerPlayer player, LivingEntity entity) {
        if (entity == player || !entity.isAlive() || entity.isSpectator() || entity instanceof ArmorStand) {
            return false;
        }
        if (entity instanceof Player other && other.isCreative()) {
            return false;
        }
        if (entity instanceof OwnableEntity owned && player.getUUID().equals(owned.getOwnerUUID())) {
            return false;
        }
        return !player.isAlliedTo(entity);
    }

    private static boolean inCone(Vec3 origin, Vec3 forward, LivingEntity target) {
        AABB box = target.getBoundingBox();
        if (box.maxY < origin.y + MIN_HEIGHT || box.minY > origin.y + MAX_HEIGHT) {
            return false;
        }
        // O ponto da caixa da criatura mais perto dos pés do Dwemer, no plano do chão
        double dx = Mth.clamp(origin.x, box.minX, box.maxX) - origin.x;
        double dz = Mth.clamp(origin.z, box.minZ, box.maxZ) - origin.z;
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance > RANGE) {
            return false;
        }
        return distance < POINT_BLANK || (dx * forward.x + dz * forward.z) / distance >= HALF_ANGLE_COS;
    }

    // Metal contra pedra: pedaços do chão saltam pelo cone todo, com poeira
    private static void shockwave(ServerLevel level, ServerPlayer player, Vec3 origin) {
        level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 1.0f, 0.6f);
        level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.4f, 1.4f);
        for (double angle = -HALF_ANGLE; angle <= HALF_ANGLE; angle += 15.0) {
            Vec3 direction = Vec3.directionFromRotation(0.0f, player.getYRot() + (float) angle);
            for (double distance = 1.0; distance <= RANGE; distance += 0.75) {
                double x = origin.x + direction.x * distance;
                double z = origin.z + direction.z * distance;
                BlockState ground = level.getBlockState(BlockPos.containing(x, origin.y - 0.2, z));
                if (!ground.isAir()) {
                    level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), x, origin.y + 0.1, z,
                            4, 0.15, 0.05, 0.15, 0.15);
                }
                // Poeira na frente da onda e ao longo do meio do cone
                if (distance + 0.75 > RANGE || Math.abs(angle) < 1.0e-3) {
                    level.sendParticles(ParticleTypes.POOF, x, origin.y + 0.2, z, 1, 0.1, 0.05, 0.1, 0.02);
                }
            }
        }
    }
}
