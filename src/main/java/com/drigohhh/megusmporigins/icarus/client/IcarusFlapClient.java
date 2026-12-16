package com.drigohhh.megusmporigins.icarus.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.client.HudBars;
import com.drigohhh.megusmporigins.icarus.IcarusFlap;
import com.drigohhh.megusmporigins.network.IcarusFlapKeyPayload;
import com.drigohhh.megusmporigins.registry.icarus.IcarusRegistry;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;
import java.util.WeakHashMap;

// O bater de asas da Réplica de Ícarus (ver IcarusFlap), lado do cliente:
// - os dois toques rápidos no pulo, planando com as asas de metal;
// - o impulso no próprio jogador (o movimento dele é do cliente);
// - a animação das asas (a pose é somada em MetalWingsLayer) e o ar empurrado por elas, de todo jogador à vista;
// - as 3 cargas embaixo da mira, com as asas abertas: cheias em dourado, e a que está carregando enchendo aos poucos.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class IcarusFlapClient {
    private static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "icarus_flaps");
    // A mesma janela do toque duplo do voo criativo (7 ticks)
    private static final long DOUBLE_TAP_MILLIS = 350;

    // A batida, em ticks: as asas sobem, descem com força e voltam à pose do voo
    private static final float RISE_END = 3.0f;
    private static final float STROKE_END = 7.0f;
    private static final float BEAT_END = 17.0f;
    private static final float RISE_ANGLE = 0.95f;
    private static final float STROKE_ANGLE = -1.0f;
    // Do meio do corpo até a ponta da asa, em blocos
    private static final double WING_SPAN = 1.4;

    private static final int CHARGE_WIDTH = 9;
    private static final int CHARGE_HEIGHT = 3;
    private static final int CHARGE_GAP = 3;
    // Abaixo da mira e do indicador de ataque vanilla (de 9 a 13 pixels abaixo do centro)
    private static final int BELOW_CENTER = 18;
    private static final int BORDER_COLOR = 0xAA000000;
    private static final int EMPTY_COLOR = 0x55FFFFFF;
    private static final int LOADING_COLOR = 0xFFA8B0B8;
    private static final int FULL_COLOR = 0xFFF2B640;
    private static final int SPENT_COLOR = 0xFFFFFFFF;
    private static final float SPENT_FLASH_MILLIS = 300.0f;

    private static boolean jumpWasDown;
    private static long lastTap;
    private static int boostTicks;
    private static long fullAt;
    private static long lastFlapMillis;
    // O tickCount de cada jogador quando ele bateu as asas
    private static final Map<AbstractClientPlayer, Integer> BEATS = new WeakHashMap<>();

    private IcarusFlapClient() {}

    // ===== O pacote do servidor =====

    public static void receive(int entityId, int ticks, long newFullAt) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || !(minecraft.level.getEntity(entityId) instanceof AbstractClientPlayer player)) {
            return;
        }
        if (player == minecraft.player) {
            fullAt = newFullAt;
            if (ticks > 0) {
                boostTicks += ticks;
                lastFlapMillis = Util.getMillis();
            }
        }
        if (ticks > 0) {
            BEATS.put(player, player.tickCount);
        }
    }

    // ===== Os dois toques =====

    // A cada quadro, e não a cada tick: um toque rápido pode começar e terminar entre dois ticks
    @SubscribeEvent
    public static void onRenderFrame(RenderFrameEvent.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        boolean down = minecraft.options.keyJump.isDown();
        boolean pressed = down && !jumpWasDown;
        jumpWasDown = down;
        // Os dois toques são já planando: o pulo que abre as asas não conta
        if (me == null || minecraft.screen != null || !IcarusFlap.canFlap(me)) {
            lastTap = 0L;
            return;
        }
        if (!pressed) {
            return;
        }
        long now = Util.getMillis();
        if (lastTap != 0L && now - lastTap <= DOUBLE_TAP_MILLIS) {
            lastTap = 0L;
            PacketDistributor.sendToServer(IcarusFlapKeyPayload.INSTANCE);
        } else {
            lastTap = now;
        }
    }

    // ===== O impulso =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (boostTicks > 0 && event.getEntity() instanceof LocalPlayer me && me == Minecraft.getInstance().player) {
            boostTicks--;
            IcarusFlap.thrust(me);
        }
    }

    // ===== A batida =====

    // Há quantos ticks este jogador bateu as asas, ou -1 se a batida já acabou. age = tickCount + parte do tick
    private static float beatAge(AbstractClientPlayer player, float age) {
        Integer start = BEATS.get(player);
        if (start == null) {
            return -1.0f;
        }
        float beat = age - start;
        return beat < 0.0f || beat >= BEAT_END ? -1.0f : beat;
    }

    // O quanto as asas saem da pose normal para a batida (0 a 1): bem abertas para os lados, mesmo num mergulho
    static float beatSpread(AbstractClientPlayer player, float age) {
        float beat = beatAge(player, age);
        if (beat < 0.0f) {
            return 0.0f;
        }
        return beat < STROKE_END
                ? smooth(Math.min(1.0f, beat / 2.0f))
                : 1.0f - smooth((beat - STROKE_END) / (BEAT_END - STROKE_END));
    }

    // O ângulo da batida: positivo é para as costas (para cima, planando), negativo é para a frente do corpo (para baixo)
    static float beatAngle(AbstractClientPlayer player, float age) {
        float beat = beatAge(player, age);
        if (beat < 0.0f) {
            return 0.0f;
        }
        if (beat < RISE_END) {
            return RISE_ANGLE * smooth(beat / RISE_END);
        }
        if (beat < STROKE_END) {
            return Mth.lerp(smooth((beat - RISE_END) / (STROKE_END - RISE_END)), RISE_ANGLE, STROKE_ANGLE);
        }
        return STROKE_ANGLE * (1.0f - smooth((beat - STROKE_END) / (BEAT_END - STROKE_END)));
    }

    private static float smooth(float t) {
        return t * t * (3.0f - 2.0f * t);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            BEATS.clear();
            boostTicks = 0;
            fullAt = 0L;
            lastTap = 0L;
            return;
        }
        if (!minecraft.player.isAlive()) {
            boostTicks = 0;
        }
        if (minecraft.isPaused() || BEATS.isEmpty()) {
            return;
        }
        BEATS.entrySet().removeIf(beat -> beat.getKey().isRemoved()
                || beatAge(beat.getKey(), beat.getKey().tickCount) < 0.0f);
        for (AbstractClientPlayer player : BEATS.keySet()) {
            if (!player.isInvisible()) {
                wind(player, Math.round(beatAge(player, player.tickCount)));
            }
        }
    }

    // O ar empurrado: fiapos saindo das pontas das asas durante a batida e, no golpe para baixo, uma lufada atrás dele
    private static void wind(AbstractClientPlayer player, int beat) {
        Vec3 look = player.getLookAngle();
        Vec3 side = look.cross(new Vec3(0.0, 1.0, 0.0));
        if (side.lengthSqr() < 1.0E-4) {
            // Olhando reto para cima ou para baixo
            float yaw = player.getYRot() * Mth.DEG_TO_RAD;
            side = new Vec3(-Mth.cos(yaw), 0.0, -Mth.sin(yaw));
        }
        side = side.normalize();
        // Para baixo da barriga dele
        Vec3 down = look.cross(side).normalize();
        if (down.y > 0.0) {
            down = down.scale(-1.0);
        }
        Vec3 center = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
        RandomSource random = player.getRandom();
        if (beat >= RISE_END && beat <= BEAT_END - 4) {
            for (int wing = -1; wing <= 1; wing += 2) {
                Vec3 tip = center.add(side.scale(wing * WING_SPAN)).subtract(look.scale(0.6));
                Vec3 push = down.scale(0.12).subtract(look.scale(0.08));
                player.level().addParticle(ParticleTypes.CLOUD, tip.x, tip.y, tip.z, push.x, push.y, push.z);
            }
        }
        if (beat == (int) RISE_END + 1) {
            Vec3 behind = center.subtract(look.scale(1.5)).add(down.scale(0.8));
            player.level().addParticle(ParticleTypes.GUST, behind.x, behind.y, behind.z, 0.0, 0.0, 0.0);
            for (int i = 0; i < 16; i++) {
                double along = (random.nextDouble() * 2.0 - 1.0) * WING_SPAN;
                Vec3 from = center.add(side.scale(along)).subtract(look.scale(0.5));
                Vec3 push = down.scale(0.25 + random.nextDouble() * 0.2).subtract(look.scale(0.2))
                        .add(side.scale(along * 0.08));
                player.level().addParticle(ParticleTypes.POOF, from.x, from.y, from.z, push.x, push.y, push.z);
            }
        }
    }

    // ===== As cargas embaixo da mira =====

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, LAYER, IcarusFlapClient::renderCharges);
    }

    private static void renderCharges(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null || minecraft.level == null || minecraft.options.hideGui || me.isSpectator()
                || me.getAttributeValue(IcarusRegistry.METAL_WINGS) < 2) {
            return;
        }
        // A conta em relação a agora, para o float não perder precisão com o gameTime grande
        float charges = IcarusFlap.charges(fullAt - minecraft.level.getGameTime(),
                deltaTracker.getGameTimeDeltaPartialTick(false));
        float flash = 1.0f - Math.clamp((Util.getMillis() - lastFlapMillis) / SPENT_FLASH_MILLIS, 0.0f, 1.0f);
        int border = HudBars.mix(BORDER_COLOR, SPENT_COLOR, flash);
        int width = IcarusFlap.MAX_CHARGES * CHARGE_WIDTH + (IcarusFlap.MAX_CHARGES - 1) * CHARGE_GAP;
        int x = graphics.guiWidth() / 2 - width / 2;
        int y = graphics.guiHeight() / 2 + BELOW_CENTER;
        for (int i = 0; i < IcarusFlap.MAX_CHARGES; i++) {
            int left = x + i * (CHARGE_WIDTH + CHARGE_GAP);
            float filled = Math.clamp(charges - i, 0.0f, 1.0f);
            graphics.fill(left - 1, y - 1, left + CHARGE_WIDTH + 1, y + CHARGE_HEIGHT + 1, border);
            graphics.fill(left, y, left + CHARGE_WIDTH, y + CHARGE_HEIGHT, EMPTY_COLOR);
            graphics.fill(left, y, left + (int) (CHARGE_WIDTH * filled), y + CHARGE_HEIGHT,
                    filled >= 1.0f ? FULL_COLOR : LOADING_COLOR);
        }
    }
}
