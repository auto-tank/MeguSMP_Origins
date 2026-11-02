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

import java.nio.file.Path;

// O mapa dos backrooms (Psychosis) vem no mod como estrutura (data/drismp/structure/backrooms.nbt) e é montado na
// dimensão drismp:backrooms na primeira vez que o servidor sobe com ela, no mesmo lugar de onde saiu (o canto em
// ORIGIN), com o 0, 0 da chegada num corredor. Todos os alvos caem no mesmo mapa.
// Para trocar o mapa: monte o novo num mundo, salve com /drismp_backrooms_save <de> <até> (a área da dimensão
// drismp:backrooms, de um canto ao outro, inclusivos, de qualquer dimensão em que se esteja; vai para
// saves/<mundo>/generated/drismp/structures/backrooms.nbt, com as entidades), troque o arquivo do mod, acerte ORIGIN e
// suba MAP_VERSION: os mundos que já têm o mapa recebem o novo por cima. O bloco de estrutura do vanilla não serve para
// salvar: ele salva no máximo 48 blocos de cada lado.
@EventBusSubscriber(modid = DriSMP.MODID)
public final class BackroomsMap {
    static final ResourceLocation STRUCTURE = ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "backrooms");
    private static final BlockPos ORIGIN = new BlockPos(-29, -3, -12);
    private static final int MAP_VERSION = 1;

    private BackroomsMap() {}

    // ===== Montagem =====

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        ServerLevel level = event.getServer().getLevel(Psychosis.LEVEL);
        if (level == null) {
            return;
        }
        MapData data = level.getDataStorage().computeIfAbsent(MapData.FACTORY, MapData.NAME);
        if (data.version >= MAP_VERSION) {
            return;
        }
        StructureTemplate template = level.getStructureManager().get(STRUCTURE).orElse(null);
        if (template == null) {
            DriSMP.LOGGER.error("[DriSMP] A estrutura {} não foi encontrada: os backrooms ficam sem mapa", STRUCTURE);
            return;
        }
        // Sem atualizar os vizinhos: portas, redstone e afins ficam exatamente como no mapa
        template.placeInWorld(level, ORIGIN, ORIGIN, new StructurePlaceSettings(), level.getRandom(), Block.UPDATE_CLIENTS);
        data.version = MAP_VERSION;
        data.setDirty();
        DriSMP.LOGGER.info("[DriSMP] Mapa dos backrooms montado (versão {})", MAP_VERSION);
    }

    // ===== Salvar um mapa novo =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("drismp_backrooms_save")
                .requires(source -> source.hasPermission(2))
                .then(Commands.argument("from", BlockPosArgument.blockPos())
                        .then(Commands.argument("to", BlockPosArgument.blockPos())
                                .executes(ctx -> save(ctx.getSource(), BlockPosArgument.getBlockPos(ctx, "from"),
                                        BlockPosArgument.getBlockPos(ctx, "to"))))));
    }

    private static int save(CommandSourceStack source, BlockPos from, BlockPos to) {
        ServerLevel level = source.getServer().getLevel(Psychosis.LEVEL);
        if (level == null) {
            source.sendFailure(Component.literal("A dimensão " + Psychosis.LEVEL.location() + " não carregou"));
            return 0;
        }
        BlockPos min = BlockPos.min(from, to);
        Vec3i size = BlockPos.max(from, to).subtract(min).offset(1, 1, 1);
        StructureTemplateManager manager = level.getStructureManager();
        StructureTemplate template = manager.getOrCreate(STRUCTURE);
        template.fillFromWorld(level, min, size, true, Blocks.STRUCTURE_VOID);
        template.setAuthor(source.getTextName());
        if (!manager.save(STRUCTURE)) {
            source.sendFailure(Component.literal("Não deu para salvar o mapa (veja o log)"));
            return 0;
        }
        Path path = manager.createAndValidatePathToGeneratedStructure(STRUCTURE, ".nbt");
        source.sendSuccess(() -> Component.literal("Mapa salvo (" + size.getX() + "×" + size.getY() + "×" + size.getZ()
                + ", a partir de " + min.toShortString() + "): " + path), true);
        return 1;
    }

    // Salvo junto com a dimensão: a versão do mapa já montado (para não montar de novo a cada vez que o servidor sobe)
    private static final class MapData extends SavedData {
        static final String NAME = DriSMP.MODID + "_backrooms";
        static final SavedData.Factory<MapData> FACTORY = new SavedData.Factory<>(MapData::new, MapData::load, null);

        int version;

        static MapData load(CompoundTag tag, HolderLookup.Provider registries) {
            MapData data = new MapData();
            data.version = tag.getInt("map_version");
            return data;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putInt("map_version", this.version);
            return tag;
        }
    }
}
