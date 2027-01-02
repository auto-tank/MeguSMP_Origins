package com.drigohhh.megusmporigins.abysswalker;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.block.abysswalker.RiftAnchorBlockEntity;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.particula.Repatriation;
import com.drigohhh.megusmporigins.phantomfantasia.Psychosis;
import com.drigohhh.megusmporigins.registry.abysswalker.AbysswalkerRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

// Rift Anchor: o poder do NeoOrigins só roda /megusmp_origins_rift_anchor; daqui para frente é o MeguSMP Origins.
// Sem âncora: o Abysswalker leva 3s para fixar uma âncora (RiftAnchorBlock) nos próprios pés; ela aparece onde ele
// estiver no fim dos 3s. O lugar é checado já no aperto e de novo no fim (precisa estar vazio e ter chão embaixo);
// dano nesses 3s cancela, sem recarga.
// Com âncora: apertar de novo o leva até ela, sem limite de distância e de qualquer dimensão (menos de dentro de uma
// psicose ou da Repatriação, e do The Hollow só para o Overworld, como qualquer saída de lá); a âncora some e a skill
// entra em recarga de 10min. Se a viagem for barrada, a âncora continua e nada é gasto.
// A âncora dura 1h; ao vencer ela se desfaz e o dono é avisado, e se alguém a quebrar antes, o dono também é avisado.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class RiftAnchor {
    public static final int CAST_TICKS = 3 * 20;
    public static final int ANCHOR_LIFETIME_TICKS = 60 * 60 * 20;
    public static final int COOLDOWN_TICKS = 10 * 60 * 20;
    private static final ParticleOptions ANCHOR_DUST = new DustParticleOptions(new Vector3f(0.55f, 0.2f, 0.95f), 1.0f);

    // Âncora sendo fixada (só no servidor): em que dimensão começou e há quantos ticks
    private static final class Cast {
        final ResourceKey<Level> dimension;
        int ticks;

        Cast(ResourceKey<Level> dimension) {
            this.dimension = dimension;
        }
    }

    private static final Map<UUID, Cast> CASTING = new HashMap<>();
    // Apertos de tecla de habilidade (SkillKeyPayload) contados quando a última âncora foi fixada: segurar a tecla
    // gera repetições que o NeoOrigins também entende como ativação, então só um aperto novo depois disso teleporta
    private static final Map<UUID, Integer> PRESSES_AT_PLACEMENT = new HashMap<>();

    private RiftAnchor() {}

    // Chamado pelo poder do Rift Anchor no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_rift_anchor")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    cast(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void cast(ServerPlayer player) {
        if (CASTING.containsKey(player.getUUID())) {
            return;
        }
        long remaining = remainingCooldown(player);
        if (remaining > 0) {
            long seconds = (remaining + 19) / 20;
            player.displayClientMessage(Component.literal("Rift Anchor em recarga (" + seconds / 60 + "m " + seconds % 60 + "s)"), true);
            return;
        }
        if (player.hasData(AbysswalkerRegistry.ANCHOR)) {
            Integer pressesAtPlacement = PRESSES_AT_PLACEMENT.get(player.getUUID());
            if (pressesAtPlacement == null || SkillKeyPayload.presses(player) > pressesAtPlacement) {
                travel(player, player.getData(AbysswalkerRegistry.ANCHOR));
            }
            return;
        }
        startCast(player);
    }

    // === Fixar a âncora ===

    private static void startCast(ServerPlayer player) {
        BlockPos pos = anchorPos(player);
        if (!canPlace(player.serverLevel(), pos)) {
            player.displayClientMessage(Component.literal("Não há espaço para a âncora nos seus pés"), true);
            return;
        }
        CASTING.put(player.getUUID(), new Cast(player.level().dimension()));
        player.displayClientMessage(Component.literal("Fixando a âncora..."), true);
        player.level().playSound(null, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5,
                SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 0.8f, 0.6f);
    }

    // O espaço dos pés do Abysswalker. Em cima de um bloco mais baixo que um bloco inteiro (laje, tapete, neve, terra
    // arada), os pés ficam dentro desse próprio bloco: aí a âncora vai no espaço logo acima dele.
    private static BlockPos anchorPos(ServerPlayer player) {
        BlockPos feet = player.blockPosition();
        return player.level().getBlockState(feet).canBeReplaced() ? feet : feet.above();
    }

    // Espaço vazio (ou substituível, como grama alta) sem líquido, com chão embaixo; no The Hollow, dentro do cubo
    private static boolean canPlace(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!state.canBeReplaced() || !state.getFluidState().isEmpty()) {
            return false;
        }
        if (TheHollow.isHollow(level) && !TheHollow.isInside(pos)) {
            return false;
        }
        return AbysswalkerRegistry.RIFT_ANCHOR.get().defaultBlockState().canSurvive(level, pos);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (Iterator<Map.Entry<UUID, Cast>> it = CASTING.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Cast> entry = it.next();
            Cast cast = entry.getValue();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null || !player.isAlive() || player.isSpectator() || player.level().dimension() != cast.dimension) {
                it.remove();
                continue;
            }

            int ticks = ++cast.ticks;
            if (ticks >= CAST_TICKS) {
                it.remove();
                place(player);
                continue;
            }
            castEffects(player.serverLevel(), anchorPos(player), ticks, player.getRandom());
        }
    }

    // Partículas de portal sendo puxadas para os pés do Abysswalker e um anel roxo girando no chão; um pulso por segundo
    private static void castEffects(ServerLevel level, BlockPos pos, int ticks, RandomSource random) {
        Vec3 center = new Vec3(pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5);
        ParticleBatch batch = new ParticleBatch(level);
        for (int i = 0; i < 2; i++) {
            Vec3 from = new Vec3(random.nextGaussian(), Math.abs(random.nextGaussian()), random.nextGaussian())
                    .normalize().scale(1.5);
            batch.add(ParticleTypes.PORTAL, center.x, center.y, center.z, 0, from.x, from.y, from.z, 1.0);
        }
        double spin = ticks * 0.25;
        for (int i = 0; i < 4; i++) {
            double angle = spin + Math.PI / 2 * i;
            batch.add(ANCHOR_DUST, center.x + 0.45 * Math.cos(angle), center.y, center.z + 0.45 * Math.sin(angle),
                    1, 0, 0, 0, 0);
        }
        batch.send();
        if (ticks % 20 == 0) {
            level.playSound(null, center.x, center.y, center.z,
                    SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 0.8f, 0.6f + ticks / 20 * 0.2f);
        }
    }

    private static void place(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BlockPos pos = anchorPos(player);
        if (!canPlace(level, pos)) {
            player.displayClientMessage(Component.literal("Não há espaço para a âncora nos seus pés"), true);
            return;
        }
        level.setBlock(pos, AbysswalkerRegistry.RIFT_ANCHOR.get().defaultBlockState(), 3);
        long expiresAt = level.getGameTime() + ANCHOR_LIFETIME_TICKS;
        if (level.getBlockEntity(pos) instanceof RiftAnchorBlockEntity anchor) {
            anchor.setup(player.getUUID(), expiresAt);
        }
        player.setData(AbysswalkerRegistry.ANCHOR, new AnchorPoint(level.dimension(), pos, expiresAt));
        PRESSES_AT_PLACEMENT.put(player.getUUID(), SkillKeyPayload.presses(player));

        player.displayClientMessage(Component.literal("Âncora fixada"), true);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5,
                30, 0.3, 0.2, 0.3, 0.08);
        level.playSound(null, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5,
                SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, SoundSource.PLAYERS, 1.0f, 1.0f);
    }

    // Qualquer dano (inclusive o que só tirou corações de absorção) cancela a preparação, sem recarga
    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && CASTING.containsKey(player.getUUID())
                && (event.getNewDamage() > 0 || event.getReduction(DamageContainer.Reduction.ABSORPTION) > 0)) {
            CASTING.remove(player.getUUID());
            BlockPos pos = anchorPos(player);
            player.displayClientMessage(Component.literal("A âncora não se firmou"), true);
            player.serverLevel().sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5,
                    10, 0.2, 0.1, 0.2, 0.02);
            player.level().playSound(null, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5,
                    SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.6f, 1.2f);
        }
    }

    // === Ir até a âncora ===

    private static void travel(ServerPlayer player, AnchorPoint point) {
        // Numa psicose ou na Repatriação a volta é a delas (o corpo, o inventário guardado): a âncora não tira ninguém
        // de lá, como o Portal da Yamato
        boolean otherDimension = player.level().dimension() != point.dimension();
        if (otherDimension && (Psychosis.hasTrip(player) || Repatriation.isRepatriating(player))) {
            player.displayClientMessage(Component.literal("A âncora não te alcança aqui"), true);
            return;
        }
        ServerLevel level = player.server.getLevel(point.dimension());
        BlockPos pos = point.pos();
        // A âncora pode estar a qualquer distância e em qualquer dimensão: carrega o chunk dela para conferir se ainda
        // existe (a dimensão some se o mod dela sair do servidor)
        if (level != null) {
            level.getChunkAt(pos);
        }
        if (level == null || !isOwnAnchor(level, pos, player.getUUID())) {
            // Foi quebrada enquanto o dono estava offline
            player.removeData(AbysswalkerRegistry.ANCHOR);
            player.displayClientMessage(Component.literal("Sua âncora foi destruída"), true);
            return;
        }

        ServerLevel from = player.serverLevel();
        Vec3 origin = player.position();
        double x = pos.getX() + 0.5;
        double y = pos.getY();
        double z = pos.getZ() + 0.5;
        player.teleportTo(level, x, y, z, player.getYRot(), player.getXRot());
        if (player.level() != level) {
            // Outra regra barrou a troca de dimensão (o The Hollow só deixa sair para o Overworld, e avisa por conta
            // própria): a âncora fica onde está, sem recarga
            return;
        }
        // Tira o registro antes de remover o bloco, para a remoção não contar como "destruída"
        player.removeData(AbysswalkerRegistry.ANCHOR);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        player.resetFallDistance();
        startCooldown(player);

        from.sendParticles(ParticleTypes.REVERSE_PORTAL, origin.x, origin.y + 1.0, origin.z, 30, 0.3, 0.6, 0.3, 0.1);
        from.playSound(null, origin.x, origin.y, origin.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, 0.6f);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, x, y + 1.0, z, 30, 0.3, 0.6, 0.3, 0.1);
        level.playSound(null, x, y, z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, 0.8f);
        level.playSound(null, x, y, z, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.PLAYERS, 0.8f, 1.0f);
    }

    private static boolean isOwnAnchor(ServerLevel level, BlockPos pos, UUID owner) {
        return level.getBlockEntity(pos) instanceof RiftAnchorBlockEntity anchor && owner.equals(anchor.owner());
    }

    // A recarga fica salva com o jogador (AbysswalkerRegistry.RIFT_ANCHOR_COOLDOWN_END)
    private static void startCooldown(ServerPlayer player) {
        player.setData(AbysswalkerRegistry.RIFT_ANCHOR_COOLDOWN_END, player.level().getGameTime() + COOLDOWN_TICKS);
    }

    // Nunca passa dos 10min, mesmo se o relógio do mundo voltar (mundo não salvo, por exemplo)
    private static long remainingCooldown(ServerPlayer player) {
        if (!player.hasData(AbysswalkerRegistry.RIFT_ANCHOR_COOLDOWN_END)) {
            return 0;
        }
        long remaining = player.getData(AbysswalkerRegistry.RIFT_ANCHOR_COOLDOWN_END) - player.level().getGameTime();
        return Math.clamp(remaining, 0, COOLDOWN_TICKS);
    }

    // === Fim da âncora ===

    // Depois de 1h a âncora se desfaz: o dono é avisado (se estava offline, ao voltar) e o bloco some se o chunk
    // estiver carregado; senão o próprio bloco some quando o chunk carregar (RiftAnchorBlockEntity)
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 20 != 0
                || !player.hasData(AbysswalkerRegistry.ANCHOR)) {
            return;
        }
        AnchorPoint point = player.getData(AbysswalkerRegistry.ANCHOR);
        if (player.level().getGameTime() < point.expiresAt()) {
            return;
        }
        player.removeData(AbysswalkerRegistry.ANCHOR);
        player.displayClientMessage(Component.literal("Sua âncora se desfez"), false);

        ServerLevel level = player.server.getLevel(point.dimension());
        BlockPos pos = point.pos();
        if (level != null && level.isLoaded(pos) && isOwnAnchor(level, pos, player.getUUID())) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            level.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5,
                    15, 0.25, 0.1, 0.25, 0.02);
            level.playSound(null, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5,
                    SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.BLOCKS, 0.8f, 1.0f);
        }
    }

    // Chamado pelo RiftAnchorBlock quando a âncora sai do mundo por qualquer motivo (quebrada, explosão, sem chão...).
    // Se o dono está online e ela ainda era a âncora dele (não foi o teleporte nem o vencimento), ele é avisado.
    public static void onAnchorRemoved(ServerLevel level, BlockPos pos, RiftAnchorBlockEntity anchor) {
        if (anchor.owner() == null || level.getGameTime() >= anchor.expiresAt()) {
            return;
        }
        MinecraftServer server = level.getServer();
        ServerPlayer owner = server.getPlayerList().getPlayer(anchor.owner());
        if (owner != null && owner.hasData(AbysswalkerRegistry.ANCHOR)
                && owner.getData(AbysswalkerRegistry.ANCHOR).isAt(level, pos)) {
            owner.removeData(AbysswalkerRegistry.ANCHOR);
            owner.displayClientMessage(Component.literal("Sua âncora foi destruída"), false);
        }
    }

    // O relógio acima da fome: os 3s de fixar e a âncora de 1h em laranja (ela existe e vence quando o anel esvaziar),
    // depois de usá-la a recarga de 10min em cinza
    public static void syncClock(ServerPlayer player) {
        long now = player.level().getGameTime();
        long activeEnd = 0L;
        int activeTicks = 0;
        Cast cast = CASTING.get(player.getUUID());
        if (cast != null) {
            activeEnd = now + Math.max(1, CAST_TICKS - cast.ticks);
            activeTicks = CAST_TICKS;
        } else if (player.hasData(AbysswalkerRegistry.ANCHOR)) {
            long expiresAt = player.getData(AbysswalkerRegistry.ANCHOR).expiresAt();
            if (expiresAt > now) {
                activeEnd = expiresAt;
                activeTicks = ANCHOR_LIFETIME_TICKS;
            }
        }
        SkillClocks.sync(player, SkillClock.RIFT_ANCHOR, VoidKeyCrafting.isAbysswalker(player), activeEnd, activeTicks,
                0L, 0, now + remainingCooldown(player), COOLDOWN_TICKS);
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        CASTING.remove(event.getEntity().getUUID());
        // A contagem de apertos recomeça do zero ao entrar de novo
        PRESSES_AT_PLACEMENT.remove(event.getEntity().getUUID());
    }
}
