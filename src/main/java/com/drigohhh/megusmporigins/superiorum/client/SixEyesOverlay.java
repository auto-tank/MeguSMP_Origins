package com.drigohhh.megusmporigins.superiorum.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.darkslayer.client.DarkSlayerRender;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

// Os seis olhos na tela de quem foi pego pelo olhar dos Seis Olhos do Superior Um (SixEyesGazePayload): três pares de
// olhos vermelhos de íris amarela, um par acima do outro como no rosto da Lua Superior Um, abrem um par depois do outro,
// encaram por um instante com as pupilas pulsando junto com o coração e fecham, em DURATION ticks. A tela fica com uma
// borda vermelha que bate junto com o coração (WARDEN_HEARTBEAT, só para a vítima).
// Texturas: six_eyes.png (512x256: o olho esquerdo em 0..256 x 0..128, o direito em 256..512 x 0..128, a pupila em
// 0..32 x 128..256 e o brilho em 32..64 x 128..160) e six_eyes_vignette.png (256x256, a borda vermelha).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class SixEyesOverlay {
    private static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "six_eyes");
    private static final ResourceLocation EYES =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "textures/gui/superior_um/six_eyes.png");
    private static final ResourceLocation VIGNETTE =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "textures/gui/superior_um/six_eyes_vignette.png");
    private static final int DURATION = 50;
    private static final int[] HEARTBEATS = {0, 12, 26};
    private static final float OPEN_TICKS = 6.0f;
    private static final float CLOSE_START = 36.0f;
    private static final float CLOSE_TICKS = 7.0f;
    // Os pares: {altura do centro, distância do meio até cada olho, largura do olho, atraso para abrir}, em frações da
    // altura da tela; o par do meio é o maior e abre primeiro
    private static final float[][] PAIRS = {
            {-0.03f, 0.21f, 0.30f, 0.0f},
            {-0.29f, 0.15f, 0.20f, 3.0f},
            {0.23f, 0.17f, 0.23f, 6.0f}};

    // -1 = sem olhos na tela
    private static int age = -1;

    private SixEyesOverlay() {}

    public static void trigger() {
        age = 0;
    }

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, LAYER, SixEyesOverlay::render);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (age < 0) {
            return;
        }
        if (minecraft.player == null || minecraft.getConnection() == null) {
            age = -1;
            return;
        }
        for (int beat : HEARTBEATS) {
            if (beat == age) {
                float volume = beat == 0 ? 1.0f : beat == HEARTBEATS[HEARTBEATS.length - 1] ? 0.55f : 0.85f;
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.WARDEN_HEARTBEAT, 0.8f, volume));
            }
        }
        age++;
        if (age > DURATION) {
            age = -1;
        }
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (age < 0 || minecraft.player == null) {
            return;
        }
        float t = Math.min(DURATION, age + deltaTracker.getGameTimeDeltaPartialTick(false));
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        float pulse = heartbeat(t);
        float envelope = DarkSlayerRender.clamp01(t / 4.0f) * DarkSlayerRender.clamp01((DURATION - t) / 10.0f);

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        // A borda vermelha, batendo junto com o coração
        graphics.setColor(1.0f, 1.0f, 1.0f, envelope * (0.55f + 0.45f * pulse));
        graphics.blit(VIGNETTE, 0, 0, width, height, 0.0f, 0.0f, 256, 256, 256, 256);
        graphics.setColor(1.0f, 1.0f, 1.0f, 1.0f);
        graphics.fill(0, 0, width, height, argb(envelope * (0.08f + 0.1f * pulse), 0x50, 0x00, 0x08));

        for (float[] pair : PAIRS) {
            float open = openness(t, pair[3]);
            if (open <= 0.02f) {
                continue;
            }
            float cy = height * (0.5f + pair[0]);
            float dx = height * pair[1];
            float eyeWidth = height * pair[2];
            eye(graphics, width * 0.5f - dx, cy, eyeWidth, open, pulse, true);
            eye(graphics, width * 0.5f + dx, cy, eyeWidth, open, pulse, false);
        }
        graphics.setColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.disableBlend();
    }

    // Um olho com o centro em (cx, cy), da largura eyeWidth (a altura é metade), aberto de 0 a 1 (as pálpebras: a altura
    // vai de 0 até a cheia), com a pupila em fenda que aperta a cada batida do coração e um brilho
    private static void eye(GuiGraphics graphics, float cx, float cy, float eyeWidth, float open, float pulse, boolean left) {
        float eyeHeight = eyeWidth * 0.5f;
        graphics.pose().pushPose();
        graphics.pose().translate(cx, cy, 0.0f);
        graphics.pose().scale(eyeWidth / 256.0f, eyeHeight / 128.0f * open, 1.0f);
        graphics.setColor(1.0f, 1.0f, 1.0f, Math.min(1.0f, open * 1.4f));
        graphics.blit(EYES, -128, -64, 256, 128, left ? 0.0f : 256.0f, 0.0f, 256, 128, 512, 256);
        // A pupila: 32x128 na textura, a fenda com 0,62 da altura do olho (dentro da íris); aperta quando o coração bate
        float squeeze = 1.0f - 0.45f * pulse;
        graphics.pose().pushPose();
        graphics.pose().scale(squeeze, 0.62f, 1.0f);
        graphics.blit(EYES, -16, -64, 32, 128, 0.0f, 128.0f, 32, 128, 512, 256);
        graphics.pose().popPose();
        // O brilho, no alto da íris, para o lado de fora
        graphics.blit(EYES, left ? -30 : -2, -38, 32, 32, 32.0f, 128.0f, 32, 32, 512, 256);
        graphics.pose().popPose();
    }

    // O quanto um par está aberto: abre de 0 a 1 depois do atraso, fica aberto e fecha a partir de CLOSE_START (o par que
    // abriu por último fecha por último)
    private static float openness(float t, float delay) {
        float opening = DarkSlayerRender.easeOut((t - delay) / OPEN_TICKS);
        float closing = DarkSlayerRender.clamp01((t - CLOSE_START - delay * 0.5f) / CLOSE_TICKS);
        return opening * (1.0f - SuperiorUmRender.smooth(closing));
    }

    // A força da batida do coração (0 a 1): sobe na hora de cada batida e cai em ~6 ticks
    private static float heartbeat(float t) {
        float strongest = 0.0f;
        for (int beat : HEARTBEATS) {
            float since = t - beat;
            if (since >= 0.0f && since < 8.0f) {
                float s = since < 1.0f ? since : 1.0f - (since - 1.0f) / 7.0f;
                strongest = Math.max(strongest, s);
            }
        }
        return strongest;
    }

    private static int argb(float alpha, int r, int g, int b) {
        int a = Math.round(DarkSlayerRender.clamp01(alpha) * 255);
        return a << 24 | r << 16 | g << 8 | b;
    }
}
