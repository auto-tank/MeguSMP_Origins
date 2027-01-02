package com.drigohhh.megusmporigins.minhoca.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.network.StructureSensePayload;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import javax.annotation.Nullable;

// As estruturas que a Minhoca Cósmica sentiu (StructureSensePayload), por 20s: um losango na cor da forma em cima de onde
// cada uma está, com o nome e a distância. Fora da vista, o losango fica na beirada da tela, do lado para onde virar.
// Desenhado na interface, e não no mundo: assim aparece através da terra, com shaders ou sem.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class StructureMarkers {
    private static final ResourceLocation LAYER = MeguSMPOrigins.id("worm_structures");
    private static final int SHOW_TICKS = 20 * 20;
    private static final int FADE_TICKS = 20;
    private static final int MARGIN = 22;

    @Nullable
    private static StructureSensePayload shown;
    private static long until;
    private static ResourceKey<Level> dimension = Level.OVERWORLD;
    // A câmera do último quadro: do mundo para a tela
    private static final Matrix4f TO_SCREEN = new Matrix4f();
    private static Vec3 camera = Vec3.ZERO;

    private StructureMarkers() {}

    public static void show(StructureSensePayload payload) {
        Level level = Minecraft.getInstance().level;
        if (level != null && payload.names().size() == payload.positions().size()) {
            shown = payload;
            until = level.getGameTime() + SHOW_TICKS;
            dimension = level.dimension();
        }
    }

    static void forget() {
        shown = null;
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (shown != null && event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            TO_SCREEN.set(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
            camera = event.getCamera().getPosition();
        }
    }

    @SubscribeEvent
    public static void onRegisterLayers(RegisterGuiLayersEvent event) {
        event.registerBelow(VanillaGuiLayers.HOTBAR, LAYER, StructureMarkers::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (shown == null || me == null || minecraft.options.hideGui) {
            return;
        }
        long left = until - me.level().getGameTime();
        if (left <= 0 || left > SHOW_TICKS || me.level().dimension() != dimension) {
            shown = null;
            return;
        }
        int alpha = Math.max(8, (int) (255 * Math.min(1.0, (double) left / FADE_TICKS)));
        for (int i = 0; i < shown.names().size(); i++) {
            Vec3 pos = Vec3.atCenterOf(shown.positions().get(i));
            mark(graphics, minecraft, pos, shown.names().get(i), (int) pos.distanceTo(me.position()), alpha << 24 | shown.color());
        }
    }

    private static void mark(GuiGraphics graphics, Minecraft minecraft, Vec3 pos, Component name, int distance, int color) {
        Vector4f point = TO_SCREEN.transform(new Vector4f((float) (pos.x - camera.x), (float) (pos.y - camera.y),
                (float) (pos.z - camera.z), 1.0f));
        float halfWidth = graphics.guiWidth() / 2.0f;
        float halfHeight = graphics.guiHeight() / 2.0f;
        float maxX = halfWidth - MARGIN;
        float maxY = halfHeight - MARGIN - 18;
        // Atrás da câmera o ponto sai espelhado: a direção é a contrária
        float depth = Math.max(0.05f, Math.abs(point.w));
        float x = point.x / depth * halfWidth;
        float y = -point.y / depth * halfHeight;
        boolean behind = point.w <= 0.05f;
        float over = Math.max(Math.abs(x) / maxX, Math.abs(y) / maxY);
        if (behind && over < 1.0f) {
            // Bem atrás dele: na beirada de baixo ou na do lado, nunca no meio da tela
            over = Math.max(over, 0.001f);
            x /= over;
            y /= over;
        } else if (over > 1.0f) {
            x /= over;
            y /= over;
        }
        int centerX = Math.round(halfWidth + x);
        int centerY = Math.round(halfHeight + y);
        diamond(graphics, centerX, centerY, 5, color & 0xFF000000);
        diamond(graphics, centerX, centerY, 4, color);
        diamond(graphics, centerX, centerY, 1, color & 0xFF000000 | 0xFFFFFF);
        int textAlpha = color & 0xFF000000;
        label(graphics, minecraft, name, centerX, centerY + 8, color);
        label(graphics, minecraft, Component.literal(distance + "m"), centerX, centerY + 18, textAlpha | 0xE8E2F2);
    }

    // O texto inteiro dentro da tela, mesmo com o losango na beirada
    private static void label(GuiGraphics graphics, Minecraft minecraft, Component text, int x, int y, int color) {
        int width = minecraft.font.width(text);
        int left = Math.clamp(x - width / 2, 2, Math.max(2, graphics.guiWidth() - width - 2));
        graphics.drawString(minecraft.font, text, left, y, color, true);
    }

    private static void diamond(GuiGraphics graphics, int x, int y, int size, int color) {
        for (int row = -size; row <= size; row++) {
            int half = size - Math.abs(row);
            graphics.fill(x - half, y + row, x + half + 1, y + row + 1, color);
        }
    }
}
