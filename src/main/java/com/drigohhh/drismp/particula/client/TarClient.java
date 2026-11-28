package com.drigohhh.drismp.particula.client;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.particula.TarDomain;
import com.drigohhh.drismp.particula.TarStock;
import com.drigohhh.drismp.phantomfantasia.InsanityView;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Partícula de Deus, lado do cliente (o estado vem dos atributos sincronizados, ver TarStock e TarDomain):
// - a barra de piche embaixo da mira (como a do Dull Edge; se a da Insanidade aparecer junto, esta desce);
// - o chão pichado em volta de quem está com o Domínio de Piche, para todos verem: as faces de bloco expostas da área
//   ficam pretas, espalhando do centro para fora como o sculk (nenhum bloco muda de verdade);
// - quem usou o Domínio sobe pelas paredes como numa vinha;
// - os afundados (Domínio a 100%) aparecem um pouco dentro do chão, e os mobs de piche, pretos.
@EventBusSubscriber(modid = DriSMP.MODID, value = Dist.CLIENT)
public final class TarClient {
    private static final ResourceLocation BAR_LAYER = ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "tar_bar");
    private static final int BAR_WIDTH = 60;
    private static final int BAR_HEIGHT = 3;
    private static final int INSANITY_BAR_OFFSET = 6;
    private static final int TAR_COLOR = 0xFF1C1724;
    private static final int TAR_SHINE = 0xFF4A3F57;

    // O chão pichado: quanto tempo o piche leva para se espalhar até a borda e de quanto em quanto tempo as faces são
    // recalculadas (ou quando ele muda de bloco)
    private static final int SPREAD_TICKS = 20;
    private static final int REBUILD_TICKS = 10;
    private static final int TAR_ALPHA = 220;
    private static final float LIFT = 0.004f;

    // Afundado: a fração da altura que fica dentro do chão. Mob de piche: quanto da cor sobra
    private static final float SINK_FRACTION = 0.2f;
    private static final float TAR_MOB_BRIGHTNESS = 0.06f;

    private static final double CLIMB_SPEED = 0.2;
    private static final double WALL_SLIDE_SPEED = -0.15;

    private record Face(BlockPos pos, Direction side, float top, double distance) {}

    private static final class Painted {
        final long start;
        BlockPos center;
        int radius;
        long builtAt;
        List<Face> faces = List.of();

        Painted(long start) {
            this.start = start;
        }
    }

    // Os chãos pichados, pelo id de rede de quem usou o Domínio
    private static final Map<Integer, Painted> PAINTED = new HashMap<>();
    // Para não pichar o mob de piche duas vezes (o desenho dele é refeito por aqui mesmo)
    private static boolean redrawing;

    private TarClient() {}

    // ===== A barra =====

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, BAR_LAYER, TarClient::renderBar);
    }

    private static void renderBar(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null || minecraft.options.hideGui || !TarStock.isParticula(me)) {
            return;
        }
        double tar = TarStock.tar(me);
        int x = graphics.guiWidth() / 2 - BAR_WIDTH / 2;
        int y = graphics.guiHeight() / 2 + 12 + (InsanityView.value() > 0 ? INSANITY_BAR_OFFSET : 0);
        int filled = (int) Math.round(BAR_WIDTH * tar / TarStock.MAX);
        graphics.fill(x - 1, y - 1, x + BAR_WIDTH + 1, y + BAR_HEIGHT + 1, 0xCC000000);
        graphics.fill(x, y, x + BAR_WIDTH, y + BAR_HEIGHT, 0x33FFFFFF);
        graphics.fill(x, y, x + filled, y + BAR_HEIGHT, TAR_COLOR);
        graphics.fill(x, y, x + filled, y + 1, TAR_SHINE);
        graphics.drawCenteredString(minecraft.font, (int) tar + "%", graphics.guiWidth() / 2, y + BAR_HEIGHT + 3, 0xFF9A8DAA);
    }

    // ===== Subir pelas paredes =====

    // Antes do movimento do tick: encostado numa parede e andando, sobe; parado, escorrega devagar; agachado, fica
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Pre event) {
        if (!(event.getEntity() instanceof LocalPlayer player) || player != Minecraft.getInstance().player
                || TarDomain.spent(player) <= 0 || !player.horizontalCollision) {
            return;
        }
        Vec3 motion = player.getDeltaMovement();
        double y;
        if (player.input.shiftKeyDown) {
            y = Math.max(motion.y, 0.0);
        } else if (player.input.forwardImpulse != 0 || player.input.leftImpulse != 0) {
            y = CLIMB_SPEED;
        } else {
            y = Math.max(motion.y, WALL_SLIDE_SPEED);
        }
        player.setDeltaMovement(motion.x, y, motion.z);
        player.resetFallDistance();
    }

    // ===== O chão pichado =====

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            PAINTED.clear();
            return;
        }
        long now = level.getGameTime();
        Map<Integer, AbstractClientPlayer> casters = new HashMap<>();
        for (AbstractClientPlayer player : level.players()) {
            if (TarDomain.spent(player) > 0) {
                casters.put(player.getId(), player);
            }
        }
        PAINTED.keySet().removeIf(id -> !casters.containsKey(id));
        casters.forEach((id, player) -> {
            Painted painted = PAINTED.computeIfAbsent(id, key -> new Painted(now));
            int radius = TarDomain.radius(TarDomain.spent(player));
            BlockPos center = player.blockPosition();
            if (!center.equals(painted.center) || radius != painted.radius || now - painted.builtAt >= REBUILD_TICKS) {
                painted.center = center;
                painted.radius = radius;
                painted.builtAt = now;
                painted.faces = collectFaces(level, center, radius);
            }
        });
    }

    // As faces de bloco à mostra na área (o topo de qualquer bloco sólido e os lados dos blocos inteiros)
    private static List<Face> collectFaces(ClientLevel level, BlockPos center, int radius) {
        List<Face> faces = new ArrayList<>();
        double reach = (radius + 0.5) * (radius + 0.5);
        BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                double distance = dx * dx + dz * dz;
                if (distance > reach) {
                    continue;
                }
                for (int dy = -TarDomain.BELOW; dy <= TarDomain.ABOVE; dy++) {
                    BlockPos pos = center.offset(dx, dy, dz);
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir()) {
                        continue;
                    }
                    VoxelShape shape = state.getCollisionShape(level, pos);
                    if (shape.isEmpty()) {
                        continue;
                    }
                    double flat = Math.sqrt(distance);
                    neighbor.setWithOffset(pos, Direction.UP);
                    if (!level.getBlockState(neighbor).isCollisionShapeFullBlock(level, neighbor)) {
                        faces.add(new Face(pos, Direction.UP, (float) Math.min(1.0, shape.max(Direction.Axis.Y)), flat));
                    }
                    if (!state.isCollisionShapeFullBlock(level, pos)) {
                        continue;
                    }
                    for (Direction side : Direction.Plane.HORIZONTAL) {
                        neighbor.setWithOffset(pos, side);
                        if (!level.getBlockState(neighbor).isCollisionShapeFullBlock(level, neighbor)) {
                            faces.add(new Face(pos, side, 1.0f, flat));
                        }
                    }
                }
            }
        }
        return faces;
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || PAINTED.isEmpty()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) {
            return;
        }
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack() != null ? event.getPoseStack() : new PoseStack();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        VertexConsumer consumer = buffers.getBuffer(RenderType.debugQuads());
        poseStack.pushPose();
        poseStack.translate(-camera.x, -camera.y, -camera.z);
        Matrix4f pose = poseStack.last().pose();
        for (Painted painted : PAINTED.values()) {
            double spread = Math.min(1.0, (level.getGameTime() - painted.start + partialTick) / SPREAD_TICKS);
            double visible = (painted.radius + 0.5) * spread;
            for (Face face : painted.faces) {
                if (face.distance() <= visible) {
                    drawFace(consumer, pose, face);
                }
            }
        }
        poseStack.popPose();
        buffers.endBatch(RenderType.debugQuads());
    }

    private static void drawFace(VertexConsumer consumer, Matrix4f pose, Face face) {
        float x = face.pos().getX();
        float y = face.pos().getY();
        float z = face.pos().getZ();
        switch (face.side()) {
            case UP -> {
                float top = y + face.top() + LIFT;
                quad(consumer, pose, x, top, z, x, top, z + 1, x + 1, top, z + 1, x + 1, top, z);
            }
            case NORTH -> quad(consumer, pose, x, y, z - LIFT, x, y + 1, z - LIFT, x + 1, y + 1, z - LIFT, x + 1, y, z - LIFT);
            case SOUTH -> quad(consumer, pose, x, y, z + 1 + LIFT, x + 1, y, z + 1 + LIFT, x + 1, y + 1, z + 1 + LIFT, x, y + 1, z + 1 + LIFT);
            case WEST -> quad(consumer, pose, x - LIFT, y, z, x - LIFT, y, z + 1, x - LIFT, y + 1, z + 1, x - LIFT, y + 1, z);
            case EAST -> quad(consumer, pose, x + 1 + LIFT, y, z, x + 1 + LIFT, y + 1, z, x + 1 + LIFT, y + 1, z + 1, x + 1 + LIFT, y, z + 1);
            default -> {
            }
        }
    }

    private static void quad(VertexConsumer consumer, Matrix4f pose, float x1, float y1, float z1, float x2, float y2, float z2,
                             float x3, float y3, float z3, float x4, float y4, float z4) {
        consumer.addVertex(pose, x1, y1, z1).setColor(0, 0, 0, TAR_ALPHA);
        consumer.addVertex(pose, x2, y2, z2).setColor(0, 0, 0, TAR_ALPHA);
        consumer.addVertex(pose, x3, y3, z3).setColor(0, 0, 0, TAR_ALPHA);
        consumer.addVertex(pose, x4, y4, z4).setColor(0, 0, 0, TAR_ALPHA);
    }

    // ===== Afundados e mobs de piche =====

    // LOWEST: depois de qualquer outro mod, para o desenho não ficar pela metade se alguém cancelar
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderLivingPre(RenderLivingEvent.Pre<?, ?> event) {
        if (redrawing) {
            return;
        }
        LivingEntity entity = event.getEntity();
        int state = TarDomain.state(entity);
        if (state == TarDomain.STATE_SUNK) {
            event.getPoseStack().pushPose();
            event.getPoseStack().translate(0.0, -entity.getBbHeight() * SINK_FRACTION, 0.0);
        } else if (state == TarDomain.STATE_TAR_MOB) {
            // Desenha de novo com todas as cores quase zeradas: o mob fica preto (com o contorno do modelo)
            event.setCanceled(true);
            redrawing = true;
            try {
                redraw(event, entity);
            } finally {
                redrawing = false;
            }
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void redraw(RenderLivingEvent.Pre<?, ?> event, LivingEntity entity) {
        LivingEntityRenderer renderer = event.getRenderer();
        renderer.render(entity, entity.getYRot(), event.getPartialTick(), event.getPoseStack(),
                new DarkBuffers(event.getMultiBufferSource(), TAR_MOB_BRIGHTNESS), event.getPackedLight());
    }

    @SubscribeEvent
    public static void onRenderLivingPost(RenderLivingEvent.Post<?, ?> event) {
        if (!redrawing && TarDomain.state(event.getEntity()) == TarDomain.STATE_SUNK) {
            event.getPoseStack().popPose();
        }
    }

    // Os buffers de desenho com a cor de cada vértice multiplicada (escurecida)
    private record DarkBuffers(MultiBufferSource delegate, float brightness) implements MultiBufferSource {
        @Override
        public VertexConsumer getBuffer(RenderType type) {
            return new DarkConsumer(delegate.getBuffer(type), brightness);
        }
    }

    private record DarkConsumer(VertexConsumer delegate, float brightness) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            delegate.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            delegate.setColor((int) (red * brightness), (int) (green * brightness), (int) (blue * brightness), alpha);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            delegate.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            delegate.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            delegate.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            delegate.setNormal(x, y, z);
            return this;
        }
    }
}
