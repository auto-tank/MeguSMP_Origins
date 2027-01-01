package com.drigohhh.megusmporigins.corrompido.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.corrompido.Corrupted;
import com.drigohhh.megusmporigins.registry.corrompido.CorrompidoRegistry;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.extensions.common.IClientMobEffectExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.WeakHashMap;

// Os Corrompidos, lado do cliente (o estado vem dos atributos sincronizados, ver Corrupted):
// - o visual no desenho do jogador (CorruptedLayer), nos dois tipos de jogador (braço largo e fino);
// - gotas roxas (as lágrimas da Obsidiana Chorona) escorrendo do corpo: começam quando falta metade da barra (1h30
//   para o aviso), raras, e vão ficando mais frequentes até o aviso; no degrau injogável também as partículas de
//   bruxa. Quem é Corrompido não vê as próprias em primeira pessoa;
// - quem está nos degraus vê as bordas da tela embaçadas e arroxeadas: leve no 1º, forte no 2º (shaders
//   corruption_light e corruption_heavy, com o programa corruption_vignette). Liga e desliga como a forma espectral
//   (SpectralFormClient), sem passar por cima de outro efeito de tela que já esteja ligado;
// - o Anjo (ou o Pinóquio) com Corrupção vê a tela escurecer em pulsos pelas bordas (a vinheta vanilla, como a Escuridão), e o ícone do
//   efeito é o da Escuridão vanilla. No nível II vem também a Escuridão de verdade (a névoa preta fechando em 15 blocos
//   e a tela apagando em pulsos) por 3s a cada 12s, e no III ela fica o tempo todo, pulsando como a do Warden. Tudo
//   desenhado aqui (névoa e tela), não o efeito vanilla, para passar por cima das imunidades como o resto da Corrupção;
// - o nome dos outros acima da cabeça é montado de novo quando a raça deles muda (a cor vem de Corrupted.onNameFormat).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class CorruptedClient {
    private static final ResourceLocation LIGHT_SHADER =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "shaders/post/corruption_light.json");
    private static final ResourceLocation HEAVY_SHADER =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "shaders/post/corruption_heavy.json");
    private static final ResourceLocation DARKNESS_LAYER =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "corruption_darkness");
    private static final ResourceLocation VIGNETTE = ResourceLocation.withDefaultNamespace("textures/misc/vignette.png");
    // Se o shader se perder (F3+T, troca de câmera), tenta de novo a cada segundo, não a cada tick
    private static final int SHADER_RETRY_TICKS = 20;
    private static final int NAME_REFRESH_TICKS = 20;
    // As gotas começam com metade da barra (1h30 jogadas)
    private static final double DRIP_START_SECONDS = CorrompidoRegistry.WARNING_SECONDS / 2.0;
    // A Escuridão da Corrupção (níveis II e III): a névoa fecha até 15 blocos, como a vanilla; no II, um pulso de 3s a
    // cada 12s; a tela apaga em ondas de 4s (como a luz na Escuridão vanilla); a força muda aos poucos, sem saltos
    private static final float DARK_FOG_END = 15.0f;
    private static final int LEVEL_TWO_PULSE_INTERVAL = 12 * 20;
    private static final int LEVEL_TWO_PULSE_TICKS = 3 * 20;
    private static final float LEVEL_TWO_PULSE_PEAK = 0.8f;
    private static final float DARK_WAVE_TICKS = 80.0f;
    private static final float DARK_SMOOTHING = 0.15f;

    private static final Map<Player, Boolean> PAINTED = new WeakHashMap<>();
    private static int shaderRetry;
    // A força da Escuridão da Corrupção (0 a 1) neste tick e no anterior
    private static float darkness;
    private static float darknessO;

    private CorruptedClient() {}

    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            EntityRenderer<? extends Player> renderer = event.getSkin(skin);
            if (renderer instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new CorruptedLayer(playerRenderer));
            }
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        updateShader(minecraft);
        if (level == null) {
            darkness = 0.0f;
            darknessO = 0.0f;
        }
        if (level == null || minecraft.isPaused()) {
            return;
        }
        darknessO = darkness;
        darkness += (darknessTarget(minecraft.player) - darkness) * DARK_SMOOTHING;
        boolean refreshNames = level.getGameTime() % NAME_REFRESH_TICKS == 0;
        for (AbstractClientPlayer player : level.players()) {
            boolean corrupted = Corrupted.isCorrupted(player);
            if (refreshNames) {
                Boolean painted = PAINTED.put(player, corrupted);
                if (painted == null ? corrupted : painted != corrupted) {
                    player.refreshDisplayName();
                }
            }
            if (corrupted) {
                drip(minecraft, level, player);
            }
        }
    }

    // ===== As gotas =====

    private static void drip(Minecraft minecraft, ClientLevel level, AbstractClientPlayer player) {
        if (player.isInvisible() || player.isSpectator()
                || (player == minecraft.player && minecraft.options.getCameraType().isFirstPerson())) {
            return;
        }
        double elapsed = Corrupted.elapsed(player);
        if (elapsed < DRIP_START_SECONDS) {
            return;
        }
        // De 1% a 12% por tick até o aviso; 15% no 1º degrau e 25% no 2º
        int stage = Corrupted.stage(elapsed);
        float chance = stage == 2 ? 0.25f : stage == 1 ? 0.15f
                : 0.01f + 0.11f * (float) ((elapsed - DRIP_START_SECONDS) / (CorrompidoRegistry.WARNING_SECONDS - DRIP_START_SECONDS));
        RandomSource random = player.getRandom();
        if (random.nextFloat() < chance) {
            level.addParticle(ParticleTypes.FALLING_OBSIDIAN_TEAR,
                    player.getX() + (random.nextDouble() - 0.5) * 0.6,
                    player.getY() + player.getBbHeight() * (0.3 + random.nextDouble() * 0.6),
                    player.getZ() + (random.nextDouble() - 0.5) * 0.6, 0.0, 0.0, 0.0);
        }
        if (stage == 2 && random.nextFloat() < 0.15f) {
            level.addParticle(ParticleTypes.WITCH,
                    player.getX() + (random.nextDouble() - 0.5) * 0.8,
                    player.getY() + random.nextDouble() * player.getBbHeight(),
                    player.getZ() + (random.nextDouble() - 0.5) * 0.8, 0.0, 0.0, 0.0);
        }
    }

    // ===== O embaçado =====

    private static void updateShader(Minecraft minecraft) {
        GameRenderer renderer = minecraft.gameRenderer;
        PostChain current = renderer.currentEffect();
        String name = current == null ? null : current.getName();
        boolean ours = LIGHT_SHADER.toString().equals(name) || HEAVY_SHADER.toString().equals(name);
        ResourceLocation wanted = wantedShader(minecraft.player);
        if (wanted != null) {
            if (wanted.toString().equals(name)) {
                return;
            }
            // Outro efeito de tela ligado (a forma espectral, o Abyss Veil...) tem a vez
            if ((current == null || ours) && shaderRetry-- <= 0) {
                renderer.loadEffect(wanted);
                shaderRetry = SHADER_RETRY_TICKS;
            }
        } else {
            shaderRetry = 0;
            if (ours) {
                // Devolve o efeito que a câmera teria normalmente (creeper/aranha/enderman no espectador) ou nenhum
                renderer.checkEntityPostEffect(minecraft.getCameraEntity());
            }
        }
    }

    @Nullable
    private static ResourceLocation wantedShader(@Nullable LocalPlayer me) {
        if (me == null || !Corrupted.isCorrupted(me) || me.isSpectator()) {
            return null;
        }
        return switch (Corrupted.stage(Corrupted.elapsed(me))) {
            case 1 -> LIGHT_SHADER;
            case 2 -> HEAVY_SHADER;
            default -> null;
        };
    }

    // ===== A Corrupção no Anjo =====

    // Abaixo das camadas da câmera (abóbora, neve em pó), por cima do mundo
    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerBelow(VanillaGuiLayers.CAMERA_OVERLAYS, DARKNESS_LAYER, CorruptedClient::renderDarkness);
    }

    // Escurece as bordas da tela em pulsos (a cada ~4s), como a Escuridão: a vinheta vanilla desenhada com mais força.
    // Com a Escuridão dos níveis II e III, a tela inteira também apaga em ondas
    private static void renderDarkness(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null || minecraft.options.hideGui) {
            return;
        }
        float partialTick = deltaTracker.getGameTimeDeltaPartialTick(false);
        float time = me.tickCount + partialTick;
        float dark = Mth.lerp(partialTick, darknessO, darkness);
        if (dark > 0.001f) {
            float wave = Math.max(0.0f, Mth.cos(time * Mth.PI * 2.0f / DARK_WAVE_TICKS));
            int alpha = Math.round(dark * (0.3f + 0.35f * wave) * 255.0f);
            graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), alpha << 24);
        }
        if (!me.hasEffect(CorrompidoRegistry.CORRUPTION_EFFECT)) {
            return;
        }
        float pulse = Mth.clamp(0.35f + 0.65f * Mth.sin(time * Mth.TWO_PI / 80.0f), 0.0f, 1.0f);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        graphics.setColor(pulse, pulse, pulse, 1.0f);
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        // Duas vezes: a vinheta vanilla sozinha é fraca demais para lembrar a Escuridão
        graphics.blit(VIGNETTE, 0, 0, -90, 0.0f, 0.0f, width, height, width, height);
        graphics.blit(VIGNETTE, 0, 0, -90, 0.0f, 0.0f, width, height, width, height);
        graphics.setColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    // A força que a Escuridão quer ter agora: 0 sem Corrupção ou no nível I; no II, um pulso suave de 3s a cada 12s; no
    // III, cheia
    private static float darknessTarget(@Nullable LocalPlayer me) {
        MobEffectInstance effect = me == null ? null : me.getEffect(CorrompidoRegistry.CORRUPTION_EFFECT);
        if (effect == null || me.isSpectator()) {
            return 0.0f;
        }
        if (effect.getAmplifier() >= 2) {
            return 1.0f;
        }
        if (effect.getAmplifier() == 1) {
            int phase = me.tickCount % LEVEL_TWO_PULSE_INTERVAL;
            return phase < LEVEL_TWO_PULSE_TICKS ? LEVEL_TWO_PULSE_PEAK * Mth.sin(phase * Mth.PI / LEVEL_TWO_PULSE_TICKS) : 0.0f;
        }
        return 0.0f;
    }

    // A névoa fecha como na Escuridão vanilla (sem afastar a que já está mais perto, na água ou na lava)
    @SubscribeEvent
    public static void onRenderFog(ViewportEvent.RenderFog event) {
        float dark = Mth.lerp((float) event.getPartialTick(), darknessO, darkness);
        if (dark <= 0.001f) {
            return;
        }
        float end = Math.min(event.getFarPlaneDistance(), Mth.lerp(dark, event.getFarPlaneDistance(), DARK_FOG_END));
        float start = event.getMode() == FogRenderer.FogMode.FOG_SKY ? 0.0f
                : Math.min(event.getNearPlaneDistance(), Mth.lerp(dark, event.getNearPlaneDistance(), DARK_FOG_END * 0.75f));
        event.setFarPlaneDistance(end);
        event.setNearPlaneDistance(Math.min(start, end));
        event.setCanceled(true);
    }

    // E preta
    @SubscribeEvent
    public static void onFogColor(ViewportEvent.ComputeFogColor event) {
        float dark = Mth.lerp((float) event.getPartialTick(), darknessO, darkness);
        if (dark <= 0.001f) {
            return;
        }
        float keep = 1.0f - dark;
        event.setRed(event.getRed() * keep);
        event.setGreen(event.getGreen() * keep);
        event.setBlue(event.getBlue() * keep);
    }

    // O ícone da Corrupção é o da Escuridão vanilla (sem textura nova), no inventário e no canto da tela
    @SubscribeEvent
    public static void onRegisterClientExtensions(RegisterClientExtensionsEvent event) {
        event.registerMobEffect(new IClientMobEffectExtensions() {
            @Override
            public boolean renderInventoryIcon(MobEffectInstance instance, EffectRenderingInventoryScreen<?> screen,
                                               GuiGraphics graphics, int x, int y, int blitOffset) {
                graphics.blit(x, y + 7, blitOffset, 18, 18, darknessIcon());
                return true;
            }

            @Override
            public boolean renderGuiIcon(MobEffectInstance instance, Gui gui, GuiGraphics graphics, int x, int y,
                                         float z, float alpha) {
                graphics.setColor(1.0f, 1.0f, 1.0f, alpha);
                graphics.blit(x + 3, y + 3, 0, 18, 18, darknessIcon());
                graphics.setColor(1.0f, 1.0f, 1.0f, 1.0f);
                return true;
            }
        }, CorrompidoRegistry.CORRUPTION_EFFECT.get());
    }

    private static TextureAtlasSprite darknessIcon() {
        return Minecraft.getInstance().getMobEffectTextures().get(MobEffects.DARKNESS);
    }
}
