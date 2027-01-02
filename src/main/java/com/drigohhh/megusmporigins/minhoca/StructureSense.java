package com.drigohhh.megusmporigins.minhoca;

import com.drigohhh.megusmporigins.network.StructureSensePayload;
import com.drigohhh.megusmporigins.skillclock.Cooldowns;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// Sentir as estruturas por perto (o Instinto da Deserta e, no nível 20, o da Aquática).
// Em vez de procurar blocos, pergunta ao próprio mundo: cada chunk já gerado sabe de quais estruturas ele faz parte
// (vale para as dos mods também). Nunca gera chunk nenhum: só olha os que estão carregados em volta do jogador.
// Mostra até MAX_FOUND, da mais perto para a mais longe: a lista no chat e, por 20s, uma marca na tela para cada uma
// (client/StructureMarkers), que só ele vê. Cavernas não contam.
public final class StructureSense {
    public static final int BASE_CHUNKS = 6;
    public static final int FAR_CHUNKS = 10;
    private static final int MAX_FOUND = 5;
    private static final int COOLDOWN_TICKS = 90 * 20;
    static final Cooldowns COOLDOWN = new Cooldowns();

    // O que foi achado: o nome e o ponto mais perto do jogador em que a estrutura existe
    public record Found(Component name, BlockPos pos, int distance) {}

    private StructureSense() {}

    static void sense(ServerPlayer player, int chunks, SoundEvent sound) {
        long left = COOLDOWN.remaining(player);
        if (left > 0) {
            player.displayClientMessage(Component.translatable("message.megusmp_origins.worm.sense_cooldown",
                    (left + 19) / 20).withStyle(ChatFormatting.GRAY), true);
            return;
        }
        COOLDOWN.start(player, COOLDOWN_TICKS);
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, 1.0f, 1.0f);
        List<Found> found = find(player, chunks);
        int color = CosmicWorm.form(player).color;
        if (found.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.megusmp_origins.worm.sense_nothing", chunks * 16)
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        player.displayClientMessage(Component.translatable("message.megusmp_origins.worm.sense_title").withColor(color), false);
        for (Found structure : found) {
            int dy = structure.pos().getY() - player.getBlockY();
            Component height = Math.abs(dy) <= 3 ? Component.translatable("message.megusmp_origins.worm.sense_level")
                    : Component.translatable(dy > 0 ? "message.megusmp_origins.worm.sense_above"
                    : "message.megusmp_origins.worm.sense_below", Math.abs(dy));
            player.displayClientMessage(Component.translatable("message.megusmp_origins.worm.sense_entry",
                    structure.name().copy().withColor(color), structure.distance(), height), false);
        }
        PacketDistributor.sendToPlayer(player, new StructureSensePayload(color,
                found.stream().map(Found::name).toList(), found.stream().map(Found::pos).toList()));
    }

    static List<Found> find(ServerPlayer player, int radius) {
        ServerLevel level = player.serverLevel();
        ChunkPos center = player.chunkPosition();
        BlockPos from = player.blockPosition();
        int range = radius * 16;
        Set<StructureStart> seen = new HashSet<>();
        List<Found> found = new ArrayList<>();
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(center.x + x, center.z + z);
                if (chunk == null) {
                    continue;
                }
                chunk.getAllReferences().forEach((structure, references) -> references.forEach(reference -> {
                    ChunkPos startPos = new ChunkPos(reference);
                    StructureStart start = level.structureManager().getStartForStructure(
                            SectionPos.bottomOf(chunk), structure,
                            level.getChunk(startPos.x, startPos.z, ChunkStatus.STRUCTURE_STARTS));
                    if (start != null && start.isValid() && seen.add(start)) {
                        BlockPos nearest = nearest(start, from);
                        int distance = (int) Math.sqrt(from.distSqr(nearest));
                        if (distance <= range) {
                            found.add(new Found(name(level, structure), nearest, distance));
                        }
                    }
                }));
            }
        }
        found.sort(Comparator.comparingInt(Found::distance));
        return List.copyOf(found.subList(0, Math.min(MAX_FOUND, found.size())));
    }

    // O ponto da estrutura mais perto do jogador, pela peça (sala, corredor) mais perto
    private static BlockPos nearest(StructureStart start, BlockPos from) {
        BlockPos best = null;
        for (StructurePiece piece : start.getPieces()) {
            BoundingBox box = piece.getBoundingBox();
            BlockPos pos = new BlockPos(Math.clamp(from.getX(), box.minX(), box.maxX()),
                    Math.clamp(from.getY(), box.minY(), box.maxY()), Math.clamp(from.getZ(), box.minZ(), box.maxZ()));
            if (best == null || pos.distSqr(from) < best.distSqr(from)) {
                best = pos;
            }
        }
        return best == null ? start.getBoundingBox().getCenter() : best;
    }

    // Estrutura não tem nome traduzido no vanilla: as dele ficam no nosso lang; as dos mods usam a chave que os mapas de
    // estruturas (Explorer's Compass e outros) já usam, ou o próprio ID arrumado
    private static Component name(ServerLevel level, Structure structure) {
        ResourceLocation id = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getKey(structure);
        if (id == null) {
            return Component.literal("?");
        }
        StringBuilder pretty = new StringBuilder();
        for (String word : id.getPath().substring(id.getPath().lastIndexOf('/') + 1).split("_")) {
            if (!word.isEmpty()) {
                pretty.append(pretty.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
        }
        if (id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE)) {
            return Component.translatableWithFallback("worm_structure.megusmp_origins." + id.getPath(), pretty.toString());
        }
        return Component.translatableWithFallback("structure." + id.getNamespace() + "." + id.getPath().replace('/', '.'),
                pretty.toString());
    }

    public static void syncClock(ServerPlayer player) {
        WormForm form = CosmicWorm.form(player);
        boolean shown = CosmicWorm.isWorm(player) && (form == WormForm.DESERT || form == WormForm.AQUATIC);
        SkillClocks.sync(player, SkillClock.WORM_SENSE, shown, 0L, 0, 0L, 0, COOLDOWN.end(player), COOLDOWN_TICKS);
    }
}
