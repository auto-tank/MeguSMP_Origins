package com.drigohhh.megusmporigins.inkling.client;

import com.drigohhh.megusmporigins.inkling.client.InkZoneView.Cell;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.bytes.ByteArrayList;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

// A tinta parada de uma área (InkZoneView), pronta para desenhar: uma lista de quads em volta do centro dela.
// - Os blocos de dentro viram faixas de até MAX_RUN blocos (menos quads); os da borda têm um contorno irregular, com os
//   cantos redondos, sempre igual no mesmo lugar do mundo.
// - Acompanha o formato de lajes, escadas e baús (uma face por degrau) e escorre pelas laterais de um bloco para o mais
//   baixo; na beira de um buraco, ela pinga.
// A textura é uma só para a área inteira (uma volta a cada TILE blocos), para não ter emenda entre os blocos.
final class InkZoneMesh {
    static final InkZoneMesh EMPTY = new InkZoneMesh(new float[0], new int[0], new byte[0]);
    static final float TILE = 4.0f;
    // Quanto fica acima do bloco (o bastante para não tremular de longe com a face dele)
    static final float LIFT = 0.012f;
    private static final int MAX_RUN = 16;
    private static final int POINTS = 16;
    private static final int STRIDE = 20;
    // Norte, leste, sul, oeste: a ordem em que o contorno anda
    private static final int[][] SIDES = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
    private static final byte UP = 4;
    private static final float[][] NORMALS = {{0, 0, -1}, {1, 0, 0}, {0, 0, 1}, {-1, 0, 0}, {0, 1, 0}};

    // Por quad: 4 vértices de x, y, z (a partir do centro da área), u, v; a luz; e para onde olha
    private final float[] vertices;
    private final int[] lights;
    private final byte[] normals;

    private InkZoneMesh(float[] vertices, int[] lights, byte[] normals) {
        this.vertices = vertices;
        this.lights = lights;
        this.normals = normals;
    }

    void draw(PoseStack.Pose pose, VertexConsumer buffer, float flow) {
        for (int quad = 0; quad < this.lights.length; quad++) {
            float[] normal = NORMALS[this.normals[quad]];
            int light = this.lights[quad];
            for (int i = quad * STRIDE; i < (quad + 1) * STRIDE; i += 5) {
                buffer.addVertex(pose, this.vertices[i], this.vertices[i + 1], this.vertices[i + 2])
                        .setColor(255, 255, 255, 255).setUv(this.vertices[i + 3] + flow, this.vertices[i + 4] + flow * 0.6f)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                        .setNormal(pose, normal[0], normal[1], normal[2]);
            }
        }
    }

    static InkZoneMesh build(ClientLevel level, BlockPos center, Long2ObjectOpenHashMap<Cell> cells,
                             Long2ObjectOpenHashMap<Cell> around) {
        return new Builder(level, center, cells, around).build();
    }

    // O topo desenhado de um bloco de chão, com a neve por cima dele
    static float top(ClientLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        BlockState above = level.getBlockState(pos.above());
        if (above.getBlock() instanceof SnowLayerBlock) {
            return 1.0f + above.getValue(SnowLayerBlock.LAYERS) / 8.0f;
        }
        VoxelShape shape = state.getShape(level, pos);
        return shape.isEmpty() ? 1.0f : (float) Math.min(1.0, shape.max(Direction.Axis.Y));
    }

    // De 0 a 1, liso e sempre igual naquele ponto do mundo
    static float noise(float x, float z) {
        return 0.5f + 0.25f * (Mth.sin(x * 2.3f + z * 1.1f) + Mth.sin(z * 2.9f - x * 1.7f + 1.3f));
    }

    // Tudo aqui dentro é contado a partir do centro da área: longe da origem do mundo, o float não daria conta
    private static final class Builder {
        private final ClientLevel level;
        private final BlockPos center;
        private final Long2ObjectOpenHashMap<Cell> cells;
        // Com as que ainda estão crescendo: a borda já conta com elas
        private final Long2ObjectOpenHashMap<Cell> around;
        private final FloatArrayList vertices = new FloatArrayList();
        private final IntArrayList lights = new IntArrayList();
        private final ByteArrayList normals = new ByteArrayList();
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        Builder(ClientLevel level, BlockPos center, Long2ObjectOpenHashMap<Cell> cells, Long2ObjectOpenHashMap<Cell> around) {
            this.level = level;
            this.center = center;
            this.cells = cells;
            this.around = around;
        }

        InkZoneMesh build() {
            LongOpenHashSet flat = new LongOpenHashSet();
            for (Long2ObjectMap.Entry<Cell> entry : this.cells.long2ObjectEntrySet()) {
                int x = ChunkPos.getX(entry.getLongKey()) - this.center.getX();
                int z = ChunkPos.getZ(entry.getLongKey()) - this.center.getZ();
                int y = entry.getValue().y - this.center.getY();
                BlockState state = this.level.getBlockState(at(x, y, z));
                boolean full = state.isSolidRender(this.level, this.pos)
                        || state.getShape(this.level, this.pos).toAabbs().size() <= 1;
                float top = y + top(this.level, this.pos);
                if (!full && top <= y + 1.0f) {
                    steps(state, x, y, z);
                } else if (!isBorder(x, z)) {
                    if (top == y + 1.0f) {
                        flat.add(column(x, z));
                    } else {
                        rect(x, z, x + 1, z + 1, top, light(x, y + 1, z));
                    }
                } else {
                    border(x, y, z, top);
                }
                sides(state, x, y, z, top);
            }
            runs(flat);
            return new InkZoneMesh(this.vertices.toFloatArray(), this.lights.toIntArray(), this.normals.toByteArray());
        }

        private BlockPos at(int x, int y, int z) {
            return this.pos.setWithOffset(this.center, x, y, z);
        }

        private long column(int x, int z) {
            return ChunkPos.asLong(x + this.center.getX(), z + this.center.getZ());
        }

        private boolean has(int x, int z) {
            return this.around.containsKey(column(x, z));
        }

        private boolean isBorder(int x, int z) {
            for (int[] side : SIDES) {
                if (!has(x + side[0], z + side[1])) {
                    return true;
                }
            }
            return false;
        }

        private int light(int x, int y, int z) {
            return LevelRenderer.getLightColor(this.level, at(x, y, z));
        }

        // Os blocos lisos de dentro, juntos em faixas
        private void runs(LongOpenHashSet flat) {
            for (long start : flat.toLongArray()) {
                int x = ChunkPos.getX(start) - this.center.getX();
                int z = ChunkPos.getZ(start) - this.center.getZ();
                int y = this.cells.get(start).y - this.center.getY();
                int light = light(x, y + 1, z);
                // As faixas começam sempre nos mesmos lugares: cada bloco só entra em uma
                if (Math.floorMod(x, MAX_RUN) != 0 && joins(flat, x - 1, z, y, light)) {
                    continue;
                }
                int end = x + 1;
                while (Math.floorMod(end, MAX_RUN) != 0 && joins(flat, end, z, y, light)) {
                    end++;
                }
                rect(x, z, end, z + 1, y + 1.0f, light);
            }
        }

        private boolean joins(LongOpenHashSet flat, int x, int z, int y, int light) {
            long column = column(x, z);
            return flat.contains(column) && this.cells.get(column).y - this.center.getY() == y && light(x, y + 1, z) == light;
        }

        private void rect(float x0, float z0, float x1, float z1, float top, int light) {
            float y = top + LIFT;
            vertex(x0, y, z0, x0, z0);
            vertex(x0, y, z1, x0, z1);
            vertex(x1, y, z1, x1, z1);
            vertex(x1, y, z0, x1, z0);
            end(light, UP);
        }

        // Escadas, caldeirões, bigornas...: o topo de cada caixa do formato
        private void steps(BlockState state, int x, int y, int z) {
            List<AABB> boxes = state.getShape(this.level, at(x, y, z)).toAabbs();
            int light = light(x, y + 1, z);
            for (AABB box : boxes) {
                rect(x + (float) box.minX, z + (float) box.minZ, x + (float) box.maxX, z + (float) box.maxZ,
                        y + (float) box.maxY, light);
            }
        }

        // Um bloco da borda: um leque em volta do centro dele, com o contorno recuado nos lados sem tinta
        private void border(int x, int y, int z, float top) {
            float[] px = new float[POINTS + 1];
            float[] pz = new float[POINTS + 1];
            for (int i = 0; i < POINTS; i++) {
                int side = i / 4;
                float t = (i % 4) / 4.0f - 0.5f;
                int[] out = SIDES[side];
                // O contorno anda no sentido do relógio: a direção de cada lado é a do próximo
                int[] along = SIDES[(side + 1) % 4];
                float dx = out[0] * 0.5f + along[0] * t;
                float dz = out[1] * 0.5f + along[1] * t;
                float keep = keep(x, y, z, side, t, x + 0.5f + dx, z + 0.5f + dz);
                int[] before = SIDES[(side + 3) % 4];
                boolean openHere = isOpenSide(x, z, side);
                int[] corner = t < 0.0f ? before : along;
                if (openHere && !has(x + corner[0], z + corner[1])) {
                    // Um canto solto: arredondado
                    float length = Mth.sqrt(dx * dx + dz * dz);
                    float round = Math.min(1.0f, 0.5f / length) * (1.0f - 0.16f * noise(x + dx, z + dz));
                    px[i] = dx * round;
                    pz[i] = dz * round;
                } else {
                    px[i] = dx - out[0] * keep;
                    pz[i] = dz - out[1] * keep;
                }
            }
            px[POINTS] = px[0];
            pz[POINTS] = pz[0];
            int light = light(x, y + 1, z);
            float cx = x + 0.5f;
            float cz = z + 0.5f;
            float height = top + LIFT;
            for (int i = 0; i < POINTS; i += 2) {
                vertex(cx, height, cz, cx, cz);
                for (int j = i + 2; j >= i; j--) {
                    vertex(cx + px[j], height, cz + pz[j], cx + px[j], cz + pz[j]);
                }
                end(light, UP);
            }
        }

        private boolean isOpenSide(int x, int z, int side) {
            return !has(x + SIDES[side][0], z + SIDES[side][1]);
        }

        // Quanto o contorno recua naquele ponto do lado
        private float keep(int x, int y, int z, int side, float t, float worldX, float worldZ) {
            if (!isOpenSide(x, z, side) || isLedge(x, y, z, side)) {
                return 0.0f;
            }
            int[] out = SIDES[side];
            int[] corner = t < 0.0f ? SIDES[(side + 3) % 4] : SIDES[(side + 1) % 4];
            // Encosta num canto de dentro da mancha: ali ele volta para a borda do bloco
            if (t == -0.5f && has(x + corner[0] + out[0], z + corner[1] + out[1])) {
                return 0.0f;
            }
            return 0.04f + 0.34f * noise(worldX, worldZ);
        }

        // A beira de um buraco: a tinta vai até o fim do bloco e pinga
        private boolean isLedge(int x, int y, int z, int side) {
            return this.level.getBlockState(at(x + SIDES[side][0], y, z + SIDES[side][1])).isAir();
        }

        // ===== As laterais =====

        private void sides(BlockState state, int x, int y, int z, float top) {
            boolean solid = state.isSolidRender(this.level, at(x, y, z));
            for (int side = 0; side < SIDES.length; side++) {
                int nextX = x + SIDES[side][0];
                int nextZ = z + SIDES[side][1];
                Cell next = this.around.get(column(nextX, nextZ));
                if (next != null) {
                    int nextY = next.y - this.center.getY();
                    float below = nextY + top(this.level, at(nextX, nextY, nextZ));
                    if (below < top - 0.02f) {
                        strip(x, z, side, -0.5f, 0.5f, top, below, below, light(nextX, nextY + 1, nextZ));
                    }
                } else if (solid && isLedge(x, y, z, side)) {
                    drips(x, z, side, top, light(nextX, y, nextZ));
                }
            }
        }


        private void drips(int x, int z, int side, float top, int light) {
            for (int i = 0; i < 4; i++) {
                float from = i / 4.0f - 0.5f;
                strip(x, z, side, from, from + 0.25f, top, top - drip(x, z, side, from), top - drip(x, z, side, from + 0.25f), light);
            }
        }

        private static float drip(int x, int z, int side, float t) {
            int[] along = SIDES[(side + 1) % 4];
            float n = noise((x + 0.5f + along[0] * t) * 3.1f, (z + 0.5f + along[1] * t) * 3.1f);
            return 0.12f + 0.75f * n * n;
        }

        // Um pedaço de lateral, da beira de cima até embaixo (cada ponta na sua altura)
        private void strip(int x, int z, int side, float from, float to, float top, float belowFrom, float belowTo, int light) {
            int[] out = SIDES[side];
            int[] along = SIDES[(side + 1) % 4];
            float edgeX = x + 0.5f + out[0] * (0.5f + LIFT);
            float edgeZ = z + 0.5f + out[1] * (0.5f + LIFT);
            // Nas quinas, passa um pouco da beira: sem fresta entre uma lateral e a outra
            float start = from == -0.5f ? from - LIFT : from;
            float finish = to == 0.5f ? to + LIFT : to;
            float fromX = edgeX + along[0] * start;
            float fromZ = edgeZ + along[1] * start;
            float toX = edgeX + along[0] * finish;
            float toZ = edgeZ + along[1] * finish;
            float u0 = out[0] != 0 ? fromZ : fromX;
            float u1 = out[0] != 0 ? toZ : toX;
            vertex(fromX, top + LIFT, fromZ, u0, -top);
            vertex(toX, top + LIFT, toZ, u1, -top);
            vertex(toX, belowTo, toZ, u1, -belowTo);
            vertex(fromX, belowFrom, fromZ, u0, -belowFrom);
            end(light, (byte) side);
            // E entre a lateral e a tinta de cima
            vertex(fromX, top + LIFT, fromZ, fromX, fromZ);
            vertex(toX, top + LIFT, toZ, toX, toZ);
            vertex(toX - out[0] * LIFT * 2.0f, top + LIFT, toZ - out[1] * LIFT * 2.0f, toX, toZ);
            vertex(fromX - out[0] * LIFT * 2.0f, top + LIFT, fromZ - out[1] * LIFT * 2.0f, fromX, fromZ);
            end(light, UP);
        }

        private void vertex(float x, float y, float z, float u, float v) {
            this.vertices.add(x);
            this.vertices.add(y);
            this.vertices.add(z);
            this.vertices.add(u / TILE);
            this.vertices.add(v / TILE);
        }

        private void end(int light, byte normal) {
            this.lights.add(light);
            this.normals.add(normal);
        }
    }
}
