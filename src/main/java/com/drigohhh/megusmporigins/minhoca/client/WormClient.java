package com.drigohhh.megusmporigins.minhoca.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.minhoca.CosmicWorm;
import com.drigohhh.megusmporigins.minhoca.WormForm;
import com.drigohhh.megusmporigins.registry.minhoca.MinhocaRegistry;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.util.TriState;

import javax.annotation.Nullable;

// A Minhoca Cósmica, lado do cliente: o que não é tela, movimento nem cauda.
// - os desenhos: a cauda em todo jogador (WormTailLayer) e as duas minhocas da Infernal (InfernalWormRenderer);
// - a voz: os sons de dor e de morte do jogador viram os da forma dele, para todos que ouvem. O servidor manda o som de
//   sempre, com o lugar; aqui ele é trocado se quem está naquele lugar é uma minhoca;
// - o nome, que some quando a forma o esconde (worm_nameless);
// - a grande da Infernal fora do calor: treme, como o strider;
// - a mira do jogo, que some enquanto a roda está aberta.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class WormClient {
    private static final String HURT = "entity.player.hurt";
    private static final String DEATH = "entity.player.death";

    private WormClient() {}

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(MinhocaRegistry.SMALL_WORM.get(), InfernalWormRenderer::new);
        event.registerEntityRenderer(MinhocaRegistry.MEDIUM_WORM.get(), InfernalWormRenderer::new);
    }

    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            EntityRenderer<? extends Player> renderer = event.getSkin(skin);
            if (renderer instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new WormTailLayer(playerRenderer));
            }
        }
    }

    // ===== A voz =====

    @SubscribeEvent
    public static void onPlaySound(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        ClientLevel level = Minecraft.getInstance().level;
        if (sound == null || level == null || sound.getSource() != SoundSource.PLAYERS) {
            return;
        }
        ResourceLocation id = sound.getLocation();
        boolean death = id.getPath().equals(DEATH);
        if (!id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) || !death && !id.getPath().startsWith(HURT)) {
            return;
        }
        SoundEvent voice = voice(level, sound, death);
        if (voice != null) {
            event.setSound(new SimpleSoundInstance(voice, SoundSource.PLAYERS, 1.0f, 1.0f, level.getRandom(),
                    sound.getX(), sound.getY(), sound.getZ()));
        }
    }

    @Nullable
    private static SoundEvent voice(ClientLevel level, SoundInstance sound, boolean death) {
        for (AbstractClientPlayer player : level.players()) {
            // O som sai de onde o servidor acha que ele está: um pouco atrás ou à frente do que aparece aqui
            if (!CosmicWorm.isWorm(player) || player.distanceToSqr(sound.getX(), sound.getY(), sound.getZ()) > 4.0) {
                continue;
            }
            return switch (CosmicWorm.form(player)) {
                case COSMIC -> death ? MinhocaRegistry.COSMIC_DEATH.get() : null;
                case AQUATIC -> death ? null : MinhocaRegistry.AQUATIC_HURT.get();
                case DESERT -> death ? MinhocaRegistry.DESERT_DEATH.get() : null;
                case INFERNAL -> death ? MinhocaRegistry.BIG_DEATH.get() : MinhocaRegistry.BIG_HURT.get();
                case SPATIAL -> death ? MinhocaRegistry.SPATIAL_DEATH.get() : null;
            };
        }
        return null;
    }

    // ===== O corpo =====

    @SubscribeEvent
    public static void onNameTag(RenderNameTagEvent event) {
        if (event.getEntity() instanceof Player player && CosmicWorm.isNameless(player)) {
            event.setCanRender(TriState.FALSE);
        }
    }

    // O mesmo tremor do vanilla (LivingEntityRenderer, de quem está congelando)
    private static float shiver(Player player) {
        return CosmicWorm.isForm(player, WormForm.INFERNAL) && CosmicWorm.power(player) < 1
                ? Mth.cos(player.tickCount * 3.25f) * Mth.PI * 0.4f : 0.0f;
    }

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        float shiver = shiver(event.getEntity());
        if (shiver != 0) {
            event.getPoseStack().mulPose(Axis.YP.rotationDegrees(shiver));
        }
    }

    @SubscribeEvent
    public static void afterRenderPlayer(RenderPlayerEvent.Post event) {
        float shiver = shiver(event.getEntity());
        if (shiver != 0) {
            event.getPoseStack().mulPose(Axis.YP.rotationDegrees(-shiver));
        }
    }

    // A mira do jogo cairia em cima do tempo de recarga, no centro da roda
    @SubscribeEvent
    public static void onGuiLayer(RenderGuiLayerEvent.Pre event) {
        if (event.getName().equals(VanillaGuiLayers.CROSSHAIR) && Minecraft.getInstance().screen instanceof WormWheelScreen) {
            event.setCanceled(true);
        }
    }

    // Outro servidor, outro mundo
    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        CatalystRange.forget();
        StructureMarkers.forget();
        WormHud.forget();
    }
}
