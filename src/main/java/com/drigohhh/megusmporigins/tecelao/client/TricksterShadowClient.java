package com.drigohhh.megusmporigins.tecelao.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.tecelao.TricksterShadow;
import com.drigohhh.megusmporigins.tecelao.TricksterShadowState;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Matrix4f;

// Sombra do Trapaceiro no cliente: não desenha quem está invisível (corpo, armadura, itens, nome e modelo somem
// juntos) e, para o próprio invisível, desenha uma névoa esmeralda ondulando nas bordas da tela.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class TricksterShadowClient {
    private static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "trickster_shadow");
    private static final int EDGE_RGB = 0x1ED97A;
    private static final int MAX_ALPHA = 0x90;
    private static final int FADE_IN_TICKS = 6;
    private static final int FADE_OUT_TICKS = 8;
    // No último 1,5s a borda pisca, avisando que a invisibilidade vai acabar
    private static final int WARNING_TICKS = 30;
    // De quantos em quantos pixels (da GUI) a ondulação da borda é amostrada
    private static final int SAMPLE_STEP = 6;
    // Faixas da beirada para dentro (fração da espessura). O degradê entre elas é feito pela placa de vídeo, e a
    // opacidade em cada uma segue (1 - fração)², então três faixas já dão a curva suave de uma névoa
    private static final float[] BAND_STOPS = {0f, 0.3f, 0.65f, 1f};

    private static final int LEFT = 0;
    private static final int RIGHT = 1;
    private static final int TOP = 2;
    private static final int BOTTOM = 3;

    private TricksterShadowClient() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().getConnection() == null) {
            TricksterShadowState.reset();
        } else {
            TricksterShadowState.tick();
        }
    }

    // Os outros jogadores não veem nada; o próprio invisível em terceira pessoa fica como na Invisibilidade vanilla.
    // Só some o jogador de verdade (o que está na lista de jogadores do mundo): a duplicata da Projeção de Duplicatas e
    // o corpo caído do mod Corpse, que são desenhados como um jogador com o mesmo UUID, continuam visíveis.
    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (!TricksterShadowState.anyHidden()) {
            return;
        }
        Player player = event.getEntity();
        if (player instanceof CloneDummyPlayer || player == Minecraft.getInstance().player) {
            return;
        }
        if (TricksterShadowState.isHidden(player.getUUID()) && player.level().getPlayerByUUID(player.getUUID()) == player) {
            event.setCanceled(true);
        }
    }

    // Os próprios passos, que o cliente toca sozinho, também a 50% enquanto invisível (os que os outros ouvem o
    // servidor já reduz em TricksterShadow, então aqui só entram os do jogador local, sem reduzir duas vezes)
    @SubscribeEvent
    public static void onPlaySound(PlayLevelSoundEvent.AtPosition event) {
        if (!TricksterShadowState.anyHidden() || !event.getLevel().isClientSide()) {
            return;
        }
        Player player = Minecraft.getInstance().player;
        if (player != null && TricksterShadowState.isHidden(player.getUUID()) && TricksterShadow.isStepOf(event, player)) {
            event.setNewVolume(event.getNewVolume() * TricksterShadow.STEP_VOLUME);
        }
    }

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, LAYER, TricksterShadowClient::renderEdges);
    }

    // Tudo vai num único lote para a placa de vídeo: cada borda é uma faixa contínua de quadriláteros com degradê
    // por vértice (umas centenas de vértices no total), em vez de um retângulo — e um desenho — por faixa de pixels
    private static void renderEdges(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        int remaining = TricksterShadowState.remaining(minecraft.player.getUUID());
        if (remaining <= 0) {
            return;
        }

        float partial = deltaTracker.getGameTimeDeltaPartialTick(false);
        float time = minecraft.player.tickCount + partial;
        float left = remaining - partial;
        float elapsed = TricksterShadow.DURATION_TICKS - left;
        float strength = Mth.clamp(elapsed / FADE_IN_TICKS, 0, 1) * Mth.clamp(left / FADE_OUT_TICKS, 0, 1);
        // Pulsa devagar; no fim, pisca rápido
        strength *= 0.75f + 0.25f * Mth.sin(time * 0.2f);
        if (left < WARNING_TICKS) {
            strength *= 0.55f + 0.45f * Math.abs(Mth.sin(time * 0.7f));
        }
        int alpha = Math.round(MAX_ALPHA * strength);
        if (alpha <= 0) {
            return;
        }

        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        int thickness = Math.max(14, Math.min(width, height) / 7);
        Matrix4f matrix = graphics.pose().last().pose();
        VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.gui());

        edge(buffer, matrix, LEFT, height, width, height, thickness, time, 0f, alpha);
        edge(buffer, matrix, RIGHT, height, width, height, thickness, time, 2.1f, alpha);
        edge(buffer, matrix, TOP, width, width, height, thickness, time, 4.2f, alpha);
        edge(buffer, matrix, BOTTOM, width, width, height, thickness, time, 6.3f, alpha);
        graphics.flush();
    }

    // Uma borda: ao longo dela ("along"), a espessura ondula; da beirada para dentro ("depth"), a cor some
    private static void edge(VertexConsumer buffer, Matrix4f matrix, int side, int length, int width, int height,
                             int thickness, float time, float phase, int alpha) {
        float depth0 = depth(thickness, 0, time, phase);
        for (int along0 = 0; along0 < length; along0 += SAMPLE_STEP) {
            int along1 = Math.min(length, along0 + SAMPLE_STEP);
            float depth1 = depth(thickness, along1, time, phase);
            for (int band = 0; band < BAND_STOPS.length - 1; band++) {
                float outer = BAND_STOPS[band];
                float inner = BAND_STOPS[band + 1];
                int outerColor = color(alpha, outer);
                int innerColor = color(alpha, inner);
                // Mesmo sentido de vértices do GuiGraphics.fill (nas bordas espelhadas, a ordem se inverte)
                if (side == LEFT || side == BOTTOM) {
                    vertex(buffer, matrix, side, along0, depth0 * outer, width, height, outerColor);
                    vertex(buffer, matrix, side, along1, depth1 * outer, width, height, outerColor);
                    vertex(buffer, matrix, side, along1, depth1 * inner, width, height, innerColor);
                    vertex(buffer, matrix, side, along0, depth0 * inner, width, height, innerColor);
                } else {
                    vertex(buffer, matrix, side, along0, depth0 * inner, width, height, innerColor);
                    vertex(buffer, matrix, side, along1, depth1 * inner, width, height, innerColor);
                    vertex(buffer, matrix, side, along1, depth1 * outer, width, height, outerColor);
                    vertex(buffer, matrix, side, along0, depth0 * outer, width, height, outerColor);
                }
            }
            depth0 = depth1;
        }
    }

    private static void vertex(VertexConsumer buffer, Matrix4f matrix, int side, float along, float depth,
                               int width, int height, int color) {
        float x = switch (side) {
            case LEFT -> depth;
            case RIGHT -> width - depth;
            default -> along;
        };
        float y = switch (side) {
            case TOP -> depth;
            case BOTTOM -> height - depth;
            default -> along;
        };
        buffer.addVertex(matrix, x, y, 0).setColor(color);
    }

    private static float depth(int thickness, int position, float time, float phase) {
        float wave = Mth.sin(position * 0.045f + time * 0.12f + phase) * 0.5f
                + Mth.sin(position * 0.11f - time * 0.07f + phase * 1.7f) * 0.5f;
        return thickness * (0.7f + 0.3f * wave);
    }

    // Mais forte na beirada da tela, sumindo suavemente para dentro
    private static int color(int alpha, float fraction) {
        float fade = 1 - fraction;
        return (Math.round(alpha * fade * fade) << 24) | EDGE_RGB;
    }
}
