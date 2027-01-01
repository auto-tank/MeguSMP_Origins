package com.drigohhh.megusmporigins.abysswalker;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

// As arenas do Hollow Break: lugares à parte dentro da dimensão do The Hollow, como a praia dos mortos é um lugar à parte
// dentro da dos backrooms. Só a skill leva até elas, e o cubo do Ponto Zero nem as enxerga (a mais perto fica a 1024
// blocos dele).
// - Cada uma ocupa uma vaga ("slot") ao longo do eixo X, a 512 blocos da outra: dois Abysswalkers podem romper o Hollow ao
//   mesmo tempo sem dividir a arena. A vaga 0 é sempre a primeira a ser usada, então quase sempre é a mesma arena.
// - 40x40 de chão preto rachado de obsidiana chorona, sobre bedrock, com um pilar em cada canto e barreiras invisíveis
//   em volta e em cima (19 blocos livres de altura).
// - É montada (e consertada) a cada uso. Ninguém quebra, coloca, derrama ou explode nada lá, fora do criativo.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class HollowArena {
    // Daqui para a frente (em X) a dimensão é das arenas: bem longe do cubo e antes da primeira delas
    private static final int REGION_START_X = 512;
    private static final int FIRST_X = 1024;
    private static final int SPACING = 512;
    private static final int CENTER_Z = 0;
    // 40x40: 20 blocos para cada lado do centro
    public static final int HALF_SIZE = 20;
    private static final int FLOOR_Y = 0;
    private static final int CEILING_Y = FLOOR_Y + 20;
    private static final int PILLAR_HEIGHT = 5;
    // Quem chega fica a pelo menos isto das paredes (e fora dos pilares)
    private static final double ARRIVAL_MARGIN = 3.0;
    // A border do cliente, com folga em volta das paredes: quem segura é a barreira
    private static final double CLIENT_BORDER_SIZE = HALF_SIZE * 2 + 24;

    // Mantém a arena inteira carregada e funcionando enquanto ela está em uso, mesmo que todos os jogadores saiam dela
    private static final TicketType<ChunkPos> TICKET =
            TicketType.create("megusmp_origins_hollow_arena", (a, b) -> Long.compare(a.toLong(), b.toLong()));
    private static final int TICKET_RADIUS = 4;

    private HollowArena() {}

    // ===== Onde fica =====

    public static boolean isArenaRegion(double x) {
        return x >= REGION_START_X;
    }

    public static boolean isIn(Entity entity) {
        return isIn(entity.level(), entity.getX());
    }

    private static boolean isIn(Level level, double x) {
        return TheHollow.isHollow(level) && isArenaRegion(x);
    }

    private static int centerX(int slot) {
        return FIRST_X + slot * SPACING;
    }

    // A vaga mais perto dessa coordenada (só faz sentido dentro da região das arenas)
    public static int slotAt(double x) {
        return Math.max(0, Mth.floor((x - FIRST_X + SPACING / 2.0) / SPACING));
    }

    // O centro da arena, em cima do chão
    public static Vec3 center(int slot) {
        return new Vec3(centerX(slot), FLOOR_Y + 1, CENTER_Z);
    }

    // Tudo entre o chão e o teto, com um bloco de folga para quem ficou enroscado na parede
    static AABB box(int slot) {
        Vec3 center = center(slot);
        return new AABB(center.x - HALF_SIZE, FLOOR_Y, center.z - HALF_SIZE,
                center.x + HALF_SIZE, CEILING_Y, center.z + HALF_SIZE).inflate(1.0);
    }

    // Onde aparece quem estava a essa distância do centro da ruptura: a mesma posição em volta dele, encolhida para
    // caber na arena (o raio de 40 blocos vira o meio lado dela)
    static Vec3 arrival(int slot, Vec3 offset, double radius) {
        double limit = HALF_SIZE - ARRIVAL_MARGIN;
        double scale = limit / radius;
        return center(slot).add(Mth.clamp(offset.x * scale, -limit, limit), 0.0, Mth.clamp(offset.z * scale, -limit, limit));
    }

    // O ponto dentro da arena mais perto de onde ele está (o mesmo, se ele já está dentro)
    static Vec3 clamp(int slot, Entity entity) {
        Vec3 center = center(slot);
        double limit = HALF_SIZE - entity.getBbWidth() / 2;
        // A folga evita brigar com os arredondamentos do cliente encostado na parede
        double slack = 0.05;
        Vec3 pos = entity.position();
        double x = Math.abs(pos.x - center.x) > limit + slack ? Mth.clamp(pos.x, center.x - limit, center.x + limit) : pos.x;
        double z = Math.abs(pos.z - center.z) > limit + slack ? Mth.clamp(pos.z, center.z - limit, center.z + limit) : pos.z;
        double top = CEILING_Y - entity.getBbHeight();
        double y = pos.y < center.y - slack ? center.y : pos.y > top + slack ? top : pos.y;
        return x == pos.x && y == pos.y && z == pos.z ? pos : new Vec3(x, y, z);
    }

    // A border que o cliente de quem está numa arena recebe: em volta dela, sem aviso vermelho
    static WorldBorder clientBorder(double x) {
        WorldBorder border = new WorldBorder();
        border.setCenter(centerX(slotAt(x)), CENTER_Z);
        border.setSize(CLIENT_BORDER_SIZE);
        border.setWarningBlocks(0);
        border.setWarningTime(0);
        return border;
    }

    // ===== Montar =====

    static void load(ServerLevel hollow, int slot) {
        ChunkPos pos = centerChunk(slot);
        hollow.getChunkSource().addRegionTicket(TICKET, pos, TICKET_RADIUS, pos);
    }

    static void unload(ServerLevel hollow, int slot) {
        ChunkPos pos = centerChunk(slot);
        hollow.getChunkSource().removeRegionTicket(TICKET, pos, TICKET_RADIUS, pos);
    }

    private static ChunkPos centerChunk(int slot) {
        return new ChunkPos(BlockPos.containing(center(slot)));
    }

    // As entidades salvas em todos os chunks da arena já foram lidas do disco
    static boolean entitiesLoaded(ServerLevel hollow, int slot) {
        ChunkPos min = new ChunkPos(BlockPos.containing(center(slot).add(-HALF_SIZE - 1, 0, -HALF_SIZE - 1)));
        ChunkPos max = new ChunkPos(BlockPos.containing(center(slot).add(HALF_SIZE, 0, HALF_SIZE)));
        return ChunkPos.rangeClosed(min, max).allMatch(pos -> hollow.areEntitiesLoaded(pos.toLong()));
    }

    // Monta a arena, ou conserta a que já existe: colocar num lugar o bloco que já está nele não custa nada
    static void build(ServerLevel hollow, int slot) {
        int centerX = centerX(slot);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -HALF_SIZE - 1; dx <= HALF_SIZE; dx++) {
            for (int dz = -HALF_SIZE - 1; dz <= HALF_SIZE; dz++) {
                boolean wall = dx < -HALF_SIZE || dx == HALF_SIZE || dz < -HALF_SIZE || dz == HALF_SIZE;
                for (int y = FLOOR_Y - 1; y <= CEILING_Y; y++) {
                    BlockState state = wall || y == CEILING_Y ? Blocks.BARRIER.defaultBlockState() : inside(dx, y, dz);
                    hollow.setBlock(pos.set(centerX + dx, y, CENTER_Z + dz), state, Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    private static BlockState inside(int dx, int y, int dz) {
        if (y < FLOOR_Y) {
            return Blocks.BEDROCK.defaultBlockState();
        }
        // Distância até a parede, igual dos quatro lados (a arena tem um número par de blocos)
        int edge = Math.min(Math.min(dx + HALF_SIZE, HALF_SIZE - 1 - dx), Math.min(dz + HALF_SIZE, HALF_SIZE - 1 - dz));
        if (y == FLOOR_Y) {
            return floor(dx, dz, edge);
        }
        // Um pilar em cada canto, com a ponta acesa
        boolean corner = (dx == -HALF_SIZE || dx == HALF_SIZE - 1) && (dz == -HALF_SIZE || dz == HALF_SIZE - 1);
        if (corner && y <= FLOOR_Y + PILLAR_HEIGHT) {
            return (y == FLOOR_Y + PILLAR_HEIGHT ? Blocks.CRYING_OBSIDIAN : Blocks.POLISHED_BLACKSTONE_BRICKS).defaultBlockState();
        }
        return Blocks.AIR.defaultBlockState();
    }

    // Chão de pedra-negra com uma moldura de obsidiana e oito rachaduras brilhando, saindo tortas do centro: o lugar onde
    // o Hollow se rompeu
    private static BlockState floor(int dx, int dz, int edge) {
        if (edge == 0) {
            return Blocks.OBSIDIAN.defaultBlockState();
        }
        // O centro da arena fica entre quatro blocos
        double x = dx + 0.5;
        double z = dz + 0.5;
        double distance = Math.sqrt(x * x + z * z);
        if (distance < 2.5) {
            return Blocks.CRYING_OBSIDIAN.defaultBlockState();
        }
        double wobble = Math.sin(distance * 0.9) * 0.9;
        double sector = Math.PI / 4;
        double angle = Math.atan2(z, x) + wobble / distance;
        double offAxis = Math.abs(Math.IEEEremainder(angle, sector)) * distance;
        // As rachaduras se afinam longe do centro
        if (offAxis < 0.75 && distance < HALF_SIZE - 2) {
            return distance < 11.0 ? Blocks.CRYING_OBSIDIAN.defaultBlockState() : Blocks.OBSIDIAN.defaultBlockState();
        }
        // Manchas fixas (sempre as mesmas) para o chão não ficar chapado
        int noise = Math.floorMod(dx * 7349 + dz * 9151 + dx * dz * 31, 9);
        return (noise == 0 ? Blocks.GILDED_BLACKSTONE : noise < 3 ? Blocks.POLISHED_BLACKSTONE : Blocks.BLACKSTONE)
                .defaultBlockState();
    }

    // ===== Nada muda a arena (colocar blocos já é cancelado por TheHollow.onPlace, que só deixa dentro do cubo) =====

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!event.getPlayer().isCreative() && event.getLevel() instanceof Level level && isIn(level, event.getPos().getX())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onExplosion(ExplosionEvent.Detonate event) {
        event.getAffectedBlocks().removeIf(pos -> isIn(event.getLevel(), pos.getX()));
    }

    @SubscribeEvent
    public static void onMobGriefing(EntityMobGriefingEvent event) {
        if (isIn(event.getEntity())) {
            event.setCanGrief(false);
        }
    }

    // Baldes (água, lava, peixe...) não passam pelo evento de colocar blocos
    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        Player player = event.getEntity();
        if (!player.isCreative() && event.getItemStack().getItem() instanceof BucketItem && isIn(player)) {
            event.setCanceled(true);
        }
    }
}
