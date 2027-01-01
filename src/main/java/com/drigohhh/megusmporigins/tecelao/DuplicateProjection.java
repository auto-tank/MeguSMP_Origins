package com.drigohhh.megusmporigins.tecelao;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.abysswalker.EnderLock;
import com.drigohhh.megusmporigins.entity.tecelao.IllusionCloneEntity;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.registry.tecelao.TecelaoRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

// Projeção de Duplicatas: o poder do NeoOrigins só roda /megusmp_origins_duplicate_projection; daqui para frente é o MeguSMP Origins.
// Aperta mirando num bloco (até 10 blocos) e uma duplicata (IllusionCloneEntity) nasce ali, olhando para o Tecelão.
// Apertar de novo troca de lugar com ela uma única vez; depois disso, apertar não faz nada até ela sumir.
// Ela some depois de 10s ou com 2 golpes, e só então começa a recarga de 25s (controlada aqui, como no Riftwalk).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class DuplicateProjection {
    public static final double CAST_RANGE = 10.0;
    public static final int DURATION_TICKS = 10 * 20;
    public static final int COOLDOWN_TICKS = 25 * 20;
    // Até onde a duplicata "cai" do ponto mirado até achar chão (mirando numa parede ou no teto)
    private static final double GROUND_SEARCH = 16.0;
    private static final ParticleOptions EMERALD_DUST = new DustParticleOptions(new Vector3f(0.1f, 0.85f, 0.45f), 1.0f);

    // Duplicata ativa de cada jogador (só no servidor). "pressesAtCast" é a contagem de apertos de tecla de habilidade
    // (SkillKeyPayload) quando ela nasceu: segurar a tecla gera repetições que o NeoOrigins também entende como
    // ativação, então só um aperto novo (soltar e apertar de novo) troca de lugar.
    private static final class Projection {
        final IllusionCloneEntity clone;
        final int pressesAtCast;
        boolean swapped;
        int ticks;

        Projection(IllusionCloneEntity clone, int pressesAtCast) {
            this.clone = clone;
            this.pressesAtCast = pressesAtCast;
        }
    }

    private static final Map<UUID, Projection> ACTIVE = new HashMap<>();
    // gameTime em que a recarga de cada jogador termina (só no servidor)
    private static final Map<UUID, Long> COOLDOWN_ENDS = new HashMap<>();

    private DuplicateProjection() {}

    // Chamado pelo poder no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_duplicate_projection")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    cast(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void cast(ServerPlayer player) {
        Projection projection = ACTIVE.get(player.getUUID());
        if (projection != null) {
            // O Ender Lock do Abysswalker prende o jogador onde está: a duplicata fica, sem a troca
            if (!projection.swapped && SkillKeyPayload.presses(player) > projection.pressesAtCast && !EnderLock.refuse(player)) {
                swap(player, projection);
            }
            return;
        }
        long remaining = remainingCooldown(player);
        if (remaining > 0) {
            player.displayClientMessage(Component.literal("Projeção de Duplicatas em recarga (" + (remaining + 19) / 20 + "s)"), true);
            return;
        }
        Vec3 spot = findSpot(player);
        if (spot == null) {
            player.displayClientMessage(Component.literal("Mire em um bloco a até " + (int) CAST_RANGE + " blocos"), true);
            return;
        }

        IllusionCloneEntity clone = IllusionCloneEntity.create(player, spot, player.getYRot() + 180);
        ServerLevel level = player.serverLevel();
        if (!level.addFreshEntity(clone)) {
            return;
        }
        ACTIVE.put(player.getUUID(), new Projection(clone, SkillKeyPayload.presses(player)));

        // O estalo de dedos que ecoa como vidro se partindo
        spawnIllusionBurst(level, spot, 40);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.8f, 1.2f);
        level.playSound(null, spot.x, spot.y, spot.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.5f, 1.6f);
        level.playSound(null, spot.x, spot.y, spot.z, SoundEvents.ILLUSIONER_PREPARE_MIRROR, SoundSource.PLAYERS, 0.8f, 1.0f);
    }

    // Onde a duplicata fica de pé: no bloco mirado (até 10 blocos). Mirando na lateral ou embaixo de um bloco,
    // ela fica no chão logo à frente. Mirando no ar, ou sem espaço para um corpo inteiro, não sai nada.
    @Nullable
    private static Vec3 findSpot(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getViewVector(1.0f).scale(CAST_RANGE));
        BlockHitResult aim = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (aim.getType() != HitResult.Type.BLOCK) {
            return null;
        }

        double halfWidth = TecelaoRegistry.ILLUSION_CLONE.get().getWidth() / 2;
        Vec3 normal = Vec3.atLowerCornerOf(aim.getDirection().getNormal());
        Vec3 above = aim.getLocation().add(normal.scale(halfWidth + 0.05));
        BlockHitResult ground = level.clip(new ClipContext(above, above.subtract(0, GROUND_SEARCH, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 spot = ground.getType() == HitResult.Type.BLOCK ? ground.getLocation() : above;

        if (!level.noCollision(TecelaoRegistry.ILLUSION_CLONE.get().getDimensions().makeBoundingBox(spot))) {
            return null;
        }
        return spot;
    }

    // Troca de lugar com a duplicata num relâmpago espectral; ela continua de pé, agora onde o Tecelão estava
    private static void swap(ServerPlayer player, Projection projection) {
        IllusionCloneEntity clone = projection.clone;
        Vec3 from = player.position();
        Vec3 to = clone.position();

        player.stopRiding();
        player.teleportTo(to.x, to.y, to.z);
        player.resetFallDistance();
        clone.teleportTo(from.x, from.y, from.z);
        projection.swapped = true;

        ServerLevel level = player.serverLevel();
        spawnIllusionBurst(level, from, 25);
        spawnIllusionBurst(level, to, 25);
        Vec3 path = to.subtract(from);
        int steps = (int) Math.ceil(path.length() * 3);
        for (int i = 0; i <= steps; i++) {
            Vec3 point = from.add(path.scale(i / (double) Math.max(1, steps))).add(0, 1.0, 0);
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, point.x, point.y, point.z, 1, 0.05, 0.3, 0.05, 0.02);
            level.sendParticles(EMERALD_DUST, point.x, point.y, point.z, 1, 0.05, 0.3, 0.05, 0);
        }
        level.playSound(null, from.x, from.y, from.z, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.7f, 1.4f);
        level.playSound(null, to.x, to.y, to.z, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.7f, 1.4f);
    }

    // M1 do Tecelão (vem do cliente pelo CloneStrikePayload): a duplicata ativa golpeia junto
    public static void onOwnerAttackPressed(ServerPlayer player) {
        Projection projection = ACTIVE.get(player.getUUID());
        if (projection != null && !projection.clone.isRemoved() && projection.clone.level() == player.level()) {
            projection.clone.strike(player);
        }
    }

    // Para os mobs não procurarem duplicatas à toa quando não existe nenhuma (ver CloneTargeting)
    public static boolean hasActiveClones() {
        return !ACTIVE.isEmpty();
    }

    // A duplicata só existe enquanto está registrada aqui; qualquer outra (ex.: /summon) se desfaz no próprio tick
    public static boolean isActive(IllusionCloneEntity clone) {
        UUID owner = clone.getOwnerUUID();
        Projection projection = owner == null ? null : ACTIVE.get(owner);
        return projection != null && projection.clone == clone;
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        for (Iterator<Map.Entry<UUID, Projection>> it = ACTIVE.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Projection> entry = it.next();
            Projection projection = entry.getValue();
            IllusionCloneEntity clone = projection.clone;
            ServerPlayer owner = server.getPlayerList().getPlayer(entry.getKey());

            // Some com o tempo, com 2 golpes (já removida), ou se o dono morre, sai ou muda de dimensão
            boolean ownerGone = owner == null || !owner.isAlive() || owner.level() != clone.level();
            if (clone.isRemoved() || ownerGone || ++projection.ticks >= DURATION_TICKS) {
                clone.dissolve();
                it.remove();
                COOLDOWN_ENDS.put(entry.getKey(), server.overworld().getGameTime() + COOLDOWN_TICKS);
                if (owner != null) {
                    owner.displayClientMessage(Component.literal("A duplicata se desfez"), true);
                }
            }
        }
    }

    private static long remainingCooldown(ServerPlayer player) {
        Long end = COOLDOWN_ENDS.get(player.getUUID());
        return end == null ? 0 : Math.max(0, end - player.server.overworld().getGameTime());
    }

    // O relógio acima da fome: a duplicata em laranja (os 10s; some antes se levar 2 golpes) e depois os 25s de recarga
    @SubscribeEvent
    public static void onClockTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        long now = player.server.overworld().getGameTime();
        Projection projection = ACTIVE.get(player.getUUID());
        long activeEnd = projection != null ? now + Math.max(1, DURATION_TICKS - projection.ticks) : 0L;
        SkillClocks.sync(player, SkillClock.DUPLICATE_PROJECTION, SlipperyPresence.has(player), activeEnd, DURATION_TICKS,
                0L, 0, now + remainingCooldown(player), COOLDOWN_TICKS);
    }

    // Névoa esmeralda com faíscas mágicas, do tamanho de um corpo
    public static void spawnIllusionBurst(ServerLevel level, Vec3 feet, int count) {
        level.sendParticles(EMERALD_DUST, feet.x, feet.y + 1.0, feet.z, count, 0.3, 0.6, 0.3, 0);
        level.sendParticles(ParticleTypes.WITCH, feet.x, feet.y + 1.0, feet.z, count / 3, 0.3, 0.6, 0.3, 0.05);
    }
}
