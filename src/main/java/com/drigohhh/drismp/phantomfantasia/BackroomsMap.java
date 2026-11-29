package com.drigohhh.drismp.phantomfantasia;

import com.drigohhh.drismp.DriSMP;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import com.drigohhh.drismp.particula.TheSeam;

import java.nio.file.Path;
import java.util.function.Function;

// Os mapas da dimensão drismp:backrooms vêm no mod como estruturas (data/drismp/structure/<nome>.nbt) e são montados nela
// na primeira vez que o servidor sobe com eles:
// - os backrooms (Psychosis), no mesmo lugar de onde saíram (o canto em -29, -3, -12), com o 0, 0 da chegada num
//   corredor. Todos os alvos caem no mesmo mapa;
// - a praia dos mortos da Repatriação da Partícula de Deus (TheSeam), centrada em X 1500, Z 0 (a chegada fica no meio
//   do mapa) e com o fundo no chão da dimensão (y = -64; a dimensão vai até y = 63). Enquanto o arquivo dela não existe
//   no mod, nada é montado.
// Para trocar um mapa: monte o novo num mundo e salve com /drismp_backrooms_save ou /drismp_seam_save <de> <até> (de um
// canto ao outro, inclusivos; vai para saves/<mundo>/generated/drismp/structures/<nome>.nbt, com as entidades). O dos
// backrooms copia a área da dimensão drismp:backrooms, de qualquer dimensão em que se esteja; o da praia copia da
// dimensão onde se está (ela pode ser montada em qualquer mundo). Troque o arquivo do mod e suba version: os mundos que
// já têm o mapa recebem o novo por cima. O bloco de estrutura do vanilla não serve para salvar: ele salva no máximo 48
// blocos de cada lado.
@EventBusSubscriber(modid = DriSMP.MODID)
public final class BackroomsMap {
    // origin: o canto de menor x, y e z onde o mapa é montado, a partir do tamanho dele. fromHere: o comando de salvar
    // copia da dimensão em que se está, e não da drismp:backrooms
    private record MapSpec(ResourceLocation structure, Function<Vec3i, BlockPos> origin, int version, String versionKey,
                           boolean required, boolean fromHere) {}

    private static final MapSpec BACKROOMS = new MapSpec(
            ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "backrooms"), size -> new BlockPos(-29, -3, -12), 1,
            "map_version", true, false);
    private static final int SEAM_BOTTOM_Y = -64;
    private static final MapSpec SEAM = new MapSpec(
            ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "the_seam"),
            size -> new BlockPos(TheSeam.ARRIVAL_X - size.getX() / 2, SEAM_BOTTOM_Y, TheSeam.ARRIVAL_Z - size.getZ() / 2),
            1, "seam_version", false, true);

    private BackroomsMap() {}

    // ===== Montagem =====

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        ServerLevel level = event.getServer().getLevel(Psychosis.LEVEL);
        if (level == null) {
            return;
        }
        MapData data = level.getDataStorage().computeIfAbsent(MapData.FACTORY, MapData.NAME);
        place(level, data, BACKROOMS);
        place(level, data, SEAM);
    }

    private static void place(ServerLevel level, MapData data, MapSpec map) {
        if (data.versions.getInt(map.versionKey()) >= map.version()) {
            return;
        }
        StructureTemplate template = level.getStructureManager().get(map.structure()).orElse(null);
        if (template == null) {
            if (map.required()) {
                DriSMP.LOGGER.error("[DriSMP] A estrutura {} não foi encontrada: o mapa fica faltando", map.structure());
            }
            return;
        }
        // Sem atualizar os vizinhos: portas, redstone e afins ficam exatamente como no mapa
        BlockPos origin = map.origin().apply(template.getSize());
        template.placeInWorld(level, origin, origin, new StructurePlaceSettings(), level.getRandom(), Block.UPDATE_CLIENTS);
        data.versions.putInt(map.versionKey(), map.version());
        data.setDirty();
        DriSMP.LOGGER.info("[DriSMP] Mapa {} montado em {} (versão {})", map.structure(), origin.toShortString(), map.version());
    }

    // ===== Salvar um mapa novo =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        register(event, "drismp_backrooms_save", BACKROOMS);
        register(event, "drismp_seam_save", SEAM);
    }

    private static void register(RegisterCommandsEvent event, String name, MapSpec map) {
        event.getDispatcher().register(Commands.literal(name)
                .requires(source -> source.hasPermission(2))
                .then(Commands.argument("from", BlockPosArgument.blockPos())
                        .then(Commands.argument("to", BlockPosArgument.blockPos())
                                .executes(ctx -> save(ctx.getSource(), map, BlockPosArgument.getBlockPos(ctx, "from"),
                                        BlockPosArgument.getBlockPos(ctx, "to"))))));
    }

    private static int save(CommandSourceStack source, MapSpec map, BlockPos from, BlockPos to) {
        ServerLevel level = map.fromHere() ? source.getLevel() : source.getServer().getLevel(Psychosis.LEVEL);
        if (level == null) {
            source.sendFailure(Component.literal("A dimensão " + Psychosis.LEVEL.location() + " não carregou"));
            return 0;
        }
        BlockPos min = BlockPos.min(from, to);
        BlockPos max = BlockPos.max(from, to);
        Vec3i size = max.subtract(min).offset(1, 1, 1);
        // Uma área só de ar quase sempre é a área (ou a dimensão) errada: nem salva
        if (BlockPos.betweenClosedStream(min, max).allMatch(pos -> level.getBlockState(pos).isAir())) {
            source.sendFailure(Component.literal("A área de " + min.toShortString() + " a " + max.toShortString() + " em "
                    + level.dimension().location() + " só tem ar: confira os cantos e a dimensão (nada foi salvo)"));
            return 0;
        }
        StructureTemplateManager manager = level.getStructureManager();
        StructureTemplate template = manager.getOrCreate(map.structure());
        template.fillFromWorld(level, min, size, true, Blocks.STRUCTURE_VOID);
        template.setAuthor(source.getTextName());
        if (!manager.save(map.structure())) {
            source.sendFailure(Component.literal("Não deu para salvar o mapa (veja o log)"));
            return 0;
        }
        Path path = manager.createAndValidatePathToGeneratedStructure(map.structure(), ".nbt");
        source.sendSuccess(() -> Component.literal("Mapa salvo (" + size.getX() + "×" + size.getY() + "×" + size.getZ()
                + ", a partir de " + min.toShortString() + " em " + level.dimension().location() + "): " + path), true);
        return 1;
    }

    // Salvo junto com a dimensão: a versão de cada mapa já montado (para não montar de novo a cada vez que o servidor
    // sobe). Os backrooms continuam em "map_version", como antes
    private static final class MapData extends SavedData {
        static final String NAME = DriSMP.MODID + "_backrooms";
        static final SavedData.Factory<MapData> FACTORY = new SavedData.Factory<>(MapData::new, MapData::load, null);

        CompoundTag versions = new CompoundTag();

        static MapData load(CompoundTag tag, HolderLookup.Provider registries) {
            MapData data = new MapData();
            data.versions = tag.copy();
            return data;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.merge(this.versions);
            return tag;
        }
    }
}
