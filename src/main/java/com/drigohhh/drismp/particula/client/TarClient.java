package com.drigohhh.drismp.particula.client;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.client.TintedBuffers;
import com.drigohhh.drismp.particula.TarDomain;
import com.drigohhh.drismp.particula.TarStock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.util.Mth;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Partícula de Deus, lado do cliente (o estado vem dos atributos sincronizados, ver TarStock e TarDomain):
// - a barra de piche em cima da fileira de fome;
// - o chão pichado em volta de quem está com o Domínio de Piche, para todos verem: as faces de bloco expostas da área
//   ficam pretas, espalhando do centro para fora como o sculk (nenhum bloco muda de verdade), com o redemoinho do Wither
//   invulnerável bem fraco por cima;
// - quem usou o Domínio sobe pelas paredes como numa vinha;
// - os afundados (Domínio a 100%) aparecem um pouco dentro do chão, e os mobs de piche, pretos.
@EventBusSubscriber(modid = DriSMP.MODID, value = Dist.CLIENT)
public final class TarClient {
    private static final ResourceLocation BAR_LAYER = ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "tar_bar");
    // A fileira de fome: 10 ícones de 9 pixels (81 de largura), uma linha de 10 pixels de altura
    private static final int BAR_WIDTH = 81;
    private static final int BAR_HEIGHT = 3;
    private static final int LINE_HEIGHT = 10;
    private static final int TAR_COLOR = 0xFF1C1724;
    private static final int TAR_SHINE = 0xFF4A3F57;

    // O chão pichado: quanto tempo o piche leva para se espalhar até a borda e de quanto em quanto tempo as faces são
    // recalculadas (ou quando ele muda de bloco)
    private static final int SPREAD_TICKS = 20;
    private static final int REBUILD_TICKS = 10;
    private static final int TAR_ALPHA = 220;
    // Quanto o piche fica acima da face do bloco (o bastante para não tremular de longe com a face)
    private static final float LIFT = 0.008f;
    // O redemoinho do Wither invulnerável por cima do piche: a textura vanilla da camada de energia dele, bem mais fraca
    // que no Wither (que usa 128) e esticada (1 volta da textura a cada 4 blocos)
    private static final ResourceLocation SWIRL_TEXTURE = ResourceLocation.withDefaultNamespace("textures/entity/wither/wither_armor.png");
    private static final int SWIRL_BRIGHTNESS = 48;
    private static final float SWIRL_SCALE = 0.25f;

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

    // Logo depois da fome: a barra fica em cima dela, e o que vem depois (as bolhas de ar) sobe mais uma linha
    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.FOOD_LEVEL, BAR_LAYER, TarClient::renderBar);
    }

    // Do tamanho da fileira de fome (alinhada à direita, como ela), com a porcentagem à esquerda. A altura de cada fileira
    // da direita fica em Gui.rightHeight (do NeoForge): a fome já subiu ela, esta barra sobe mais uma linha
    private static void renderBar(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null || minecraft.options.hideGui || !TarStock.isParticula(me)) {
            return;
        }
        double tar = TarStock.tar(me);
        int right = graphics.guiWidth() / 2 + 91;
        int x = right - BAR_WIDTH;
        int top = graphics.guiHeight() - minecraft.gui.rightHeight;
        int y = top + 3;
        int filled = (int) Math.round(BAR_WIDTH * tar / TarStock.MAX);
        graphics.fill(x - 1, y - 1, right + 1, y + BAR_HEIGHT + 1, 0xCC000000);
        graphics.fill(x, y, right, y + BAR_HEIGHT, 0x33FFFFFF);
        graphics.fill(x, y, x + filled, y + BAR_HEIGHT, TAR_COLOR);
        graphics.fill(x, y, x + filled, y + 1, TAR_SHINE);
        String percent = (int) tar + "%";
        graphics.drawString(minecraft.font, percent, x - 3 - minecraft.font.width(percent), top + 1, 0xFF9A8DAA);
        minecraft.gui.rightHeight += LINE_HEIGHT;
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

    // As faces de bloco à mostra na área: o topo de qualquer bloco opaco (terra, pedra, lajes...) e os lados dos cubos
    // opacos inteiros. Folhas, vidro, grades e afins não são pintados (o preto cobriria os buracos deles e viraria um
    // quadrado escuro no meio da folhagem) e contam como abertos: o chão embaixo deles é pintado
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
                    if (state.isAir() || !state.canOcclude()) {
                        continue;
                    }
                    VoxelShape shape = state.getCollisionShape(level, pos);
                    if (shape.isEmpty()) {
                        continue;
                    }
                    double flat = Math.sqrt(distance);
                    neighbor.setWithOffset(pos, Direction.UP);
                    if (!level.getBlockState(neighbor).isSolidRender(level, neighbor)) {
                        faces.add(new Face(pos, Direction.UP, (float) Math.min(1.0, shape.max(Direction.Axis.Y)), flat));
                    }
                    if (!state.isSolidRender(level, pos)) {
                        continue;
                    }
                    for (Direction side : Direction.Plane.HORIZONTAL) {
                        neighbor.setWithOffset(pos, side);
                        if (!level.getBlockState(neighbor).isSolidRender(level, neighbor)) {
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
        float time = level.getGameTime() + partialTick;
        Vec3 camera = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack() != null ? event.getPoseStack() : new PoseStack();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        poseStack.pushPose();
        poseStack.translate(-camera.x, -camera.y, -camera.z);
        PoseStack.Pose pose = poseStack.last();
        List<Face> visible = new ArrayList<>();
        for (Painted painted : PAINTED.values()) {
            double spread = Math.min(1.0, (time - painted.start) / SPREAD_TICKS);
            double reach = (painted.radius + 0.5) * spread;
            for (Face face : painted.faces) {
                if (face.distance() <= reach) {
                    visible.add(face);
                }
            }
        }
        // O piche preto
        VertexConsumer tar = buffers.getBuffer(RenderType.debugQuads());
        for (Face face : visible) {
            float[] corners = corners(face, LIFT);
            for (int i = 0; i < 12; i += 3) {
                tar.addVertex(pose.pose(), corners[i], corners[i + 1], corners[i + 2]).setColor(0, 0, 0, TAR_ALPHA);
            }
        }
        buffers.endBatch(RenderType.debugQuads());
        // Por cima, o redemoinho do Wither invulnerável (a camada de energia em volta dele), bem fraco e andando devagar
        RenderType swirlType = RenderType.energySwirl(SWIRL_TEXTURE, Mth.cos(time * 0.02f) * 3.0f % 1.0f, time * 0.01f % 1.0f);
        VertexConsumer swirl = buffers.getBuffer(swirlType);
        for (Face face : visible) {
            float[] corners = corners(face, LIFT * 2);
            Vec3i normal = face.side().getNormal();
            for (int i = 0; i < 12; i += 3) {
                float x = corners[i];
                float y = corners[i + 1];
                float z = corners[i + 2];
                float u = (face.side().getAxis() == Direction.Axis.X ? z : x) * SWIRL_SCALE;
                float v = (face.side() == Direction.UP ? z : y) * SWIRL_SCALE;
                swirl.addVertex(pose.pose(), x, y, z).setColor(SWIRL_BRIGHTNESS, SWIRL_BRIGHTNESS, SWIRL_BRIGHTNESS, 255)
                        .setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                        .setNormal(pose, normal.getX(), normal.getY(), normal.getZ());
            }
        }
        buffers.endBatch(swirlType);
        poseStack.popPose();
    }

    // Os 4 cantos da face (x, y, z de cada um), um pouco para fora do bloco
    private static float[] corners(Face face, float lift) {
        float x = face.pos().getX();
        float y = face.pos().getY();
        float z = face.pos().getZ();
        return switch (face.side()) {
            case UP -> {
                float top = y + face.top() + lift;
                yield new float[] {x, top, z, x, top, z + 1, x + 1, top, z + 1, x + 1, top, z};
            }
            case NORTH -> new float[] {x, y, z - lift, x, y + 1, z - lift, x + 1, y + 1, z - lift, x + 1, y, z - lift};
            case SOUTH -> new float[] {x, y, z + 1 + lift, x + 1, y, z + 1 + lift, x + 1, y + 1, z + 1 + lift, x, y + 1, z + 1 + lift};
            case WEST -> new float[] {x - lift, y, z, x - lift, y, z + 1, x - lift, y + 1, z + 1, x - lift, y + 1, z};
            case EAST -> new float[] {x + 1 + lift, y, z, x + 1 + lift, y + 1, z, x + 1 + lift, y + 1, z + 1, x + 1 + lift, y, z + 1};
            default -> new float[12];
        };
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
                new TintedBuffers(event.getMultiBufferSource(), TAR_MOB_BRIGHTNESS, -1), event.getPackedLight());
    }

    @SubscribeEvent
    public static void onRenderLivingPost(RenderLivingEvent.Post<?, ?> event) {
        if (!redrawing && TarDomain.state(event.getEntity()) == TarDomain.STATE_SUNK) {
            event.getPoseStack().popPose();
        }
    }
}
