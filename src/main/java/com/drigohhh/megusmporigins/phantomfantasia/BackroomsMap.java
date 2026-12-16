package com.drigohhh.megusmporigins.phantomfantasia;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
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
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import com.drigohhh.megusmporigins.particula.TheSeam;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Function;

// Os mapas da dimensão megusmp_origins:backrooms vêm no mod como estruturas (data/megusmp_origins/structure/<nome>.nbt) e são montados nela
// na primeira vez que o servidor sobe com eles:
// - os backrooms (Psychosis), no mesmo lugar de onde saíram (o canto em -29, -3, -12), com o 0, 0 da chegada num
//   corredor. Todos os alvos caem no mesmo mapa;
// - a praia dos mortos da Repatriação da Partícula de Deus (TheSeam), centrada em X 1500, Z 0 (a chegada fica no meio
//   do mapa) e com o fundo no chão da dimensão (y = -64; a dimensão vai até y = 63). Enquanto o arquivo dela não existe
//   no mod, nada é montado.
// A montagem é feita em fatias, uma por tick, logo depois que o servidor sobe (o The Seam leva alguns segundos), e o mapa
// sai exatamente como foi salvo: nada escorre, cai nem se reconecta.
// Para trocar um mapa: monte o novo num mundo e salve com /megusmp_origins_backrooms_save ou /megusmp_origins_seam_save <de> <até> (de um
// canto ao outro, inclusivos; vai para saves/<mundo>/generated/megusmp_origins/structures/<nome>.nbt, com as entidades). O dos
// backrooms copia a área da dimensão megusmp_origins:backrooms, de qualquer dimensão em que se esteja; o da praia copia da
// dimensão onde se está (ela pode ser montada em qualquer mundo). Troque o arquivo do mod e suba version: os mundos que
// já têm o mapa recebem o novo por cima. O bloco de estrutura do vanilla não serve para salvar: ele salva no máximo 48
// blocos de cada lado.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class BackroomsMap {
    // origin: o canto de menor x, y e z onde o mapa é montado, a partir do tamanho dele. fromHere: o comando de salvar
    // copia da dimensão em que se está, e não da megusmp_origins:backrooms
    private record MapSpec(ResourceLocation structure, Function<Vec3i, BlockPos> origin, int version, String versionKey,
                           boolean required, boolean fromHere) {}

    private static final MapSpec BACKROOMS = new MapSpec(
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "backrooms"), size -> new BlockPos(-29, -3, -12), 1,
            "map_version", true, false);
    private static final int SEAM_BOTTOM_Y = -64;
    private static final MapSpec SEAM = new MapSpec(
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "the_seam"),
            size -> new BlockPos(TheSeam.ARRIVAL_X - size.getX() / 2, SEAM_BOTTOM_Y, TheSeam.ARRIVAL_Z - size.getZ() / 2),
            1, "seam_version", false, true);

    // Um tick monta uma fatia de 32 blocos em X (com a altura e o Z inteiros). O The Seam tem mais de 5 milhões de
    // blocos (o ar conta): montado num tick só, ele passa dos 60s e o watchdog derruba o servidor
    private static final int SLICE_WIDTH = 32;

    // Um mapa sendo montado, fatia por fatia (só no servidor)
    private static final class Job {
        final ServerLevel level;
        final MapData data;
        final MapSpec map;
        final StructureTemplate template;
        final BlockPos origin;
        final BoundingBox area;
        int nextX;

        Job(ServerLevel level, MapData data, MapSpec map, StructureTemplate template, BlockPos origin, BoundingBox area) {
            this.level = level;
            this.data = data;
            this.map = map;
            this.template = template;
            this.origin = origin;
            this.area = area;
            this.nextX = area.minX();
        }
    }

    private static final Deque<Job> JOBS = new ArrayDeque<>();

    private BackroomsMap() {}

    // ===== Montagem =====

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        JOBS.clear();
        ServerLevel level = event.getServer().getLevel(Psychosis.LEVEL);
        if (level == null) {
            return;
        }
        MapData data = level.getDataStorage().computeIfAbsent(MapData.FACTORY, MapData.NAME);
        queue(level, data, BACKROOMS);
        queue(level, data, SEAM);
    }

    private static void queue(ServerLevel level, MapData data, MapSpec map) {
        if (data.versions.getInt(map.versionKey()) >= map.version()) {
            return;
        }
        StructureTemplate template = level.getStructureManager().get(map.structure()).orElse(null);
        if (template == null) {
            if (map.required()) {
                MeguSMPOrigins.LOGGER.error("[MeguSMP Origins] A estrutura {} não foi encontrada: o mapa fica faltando", map.structure());
            }
            return;
        }
        Vec3i size = template.getSize();
        BlockPos origin = map.origin().apply(size);
        BoundingBox area = BoundingBox.fromCorners(origin, origin.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1));
        JOBS.add(new Job(level, data, map, template, origin, area));
        int slices = (size.getX() + SLICE_WIDTH - 1) / SLICE_WIDTH;
        MeguSMPOrigins.LOGGER.info("[MeguSMP Origins] Montando o mapa {} em {} ({}×{}×{}, em {} partes, uma por tick)", map.structure(),
                origin.toShortString(), size.getX(), size.getY(), size.getZ(), slices);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        Job job = JOBS.peek();
        if (job == null) {
            return;
        }
        BoundingBox area = job.area;
        int maxX = Math.min(job.nextX + SLICE_WIDTH - 1, area.maxX());
        BoundingBox slice = new BoundingBox(job.nextX, area.minY(), area.minZ(), maxX, area.maxY(), area.maxZ());
        // Exatamente como no mapa: sem mexer na água dos blocos (o mapa já traz quais estão alagados; o tratamento do
        // vanilla é o que deixava a montagem lentíssima num mapa embaixo d'água), sem recalcular os blocos vizinhos (portas,
        // cercas, redstone e afins ficam como foram salvos) e sem atualizar os vizinhos. As entidades da fatia vêm junto
        StructurePlaceSettings settings = new StructurePlaceSettings()
                .setBoundingBox(slice)
                .setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING)
                .setKnownShape(true);
        job.template.placeInWorld(job.level, job.origin, job.origin, settings, job.level.getRandom(),
                Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        // Colocar a água e a areia agenda um tick para cada bloco (milhões, na praia): sem eles, nada escorre nem cai, e o
        // mapa fica parado como foi montado
        job.level.getBlockTicks().clearArea(slice);
        job.level.getFluidTicks().clearArea(slice);
        job.nextX = maxX + 1;
        if (job.nextX > area.maxX()) {
            finish(job);
        }
    }

    // A versão fica salva junto com os blocos (a dimensão é salva na hora): se o servidor cair antes, o mapa é montado de
    // novo inteiro na próxima vez. O mapa sai da memória (o do The Seam ocupa centenas de MB)
    private static void finish(Job job) {
        JOBS.poll();
        job.data.versions.putInt(job.map.versionKey(), job.map.version());
        job.data.setDirty();
        job.level.getStructureManager().remove(job.map.structure());
        job.level.save(null, false, job.level.noSave);
        MeguSMPOrigins.LOGGER.info("[MeguSMP Origins] Mapa {} montado em {} (versão {})", job.map.structure(), job.origin.toShortString(),
                job.map.version());
    }

    // Desligou no meio: a versão não foi salva, então o mapa é montado de novo na próxima vez
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        JOBS.clear();
    }

    // ===== Salvar um mapa novo =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        register(event, "megusmp_origins_backrooms_save", BACKROOMS);
        register(event, "megusmp_origins_seam_save", SEAM);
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
        static final String NAME = MeguSMPOrigins.MODID + "_backrooms";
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
