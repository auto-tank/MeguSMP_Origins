package com.drigohhh.megusmporigins.icarus.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.icarus.IcarusRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.extensions.common.IClientMobEffectExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

// Réplica de Ícarus, lado do cliente.
// - Põe as asas de metal (MetalWingsLayer) no desenho dos dois tipos de jogador (braço largo e fino).
// - Esconde o efeito interno Molhado (megusmp_origins:wet) da lista de efeitos do inventário e do HUD.
// - Apagão do O conhecimento é o seu sol: enquanto a Réplica está com Cegueira, a névoa fica a ~4 blocos (a vanilla
//   fica em 5), nas mesmas proporções da Cegueira vanilla, como os olhos atrofiados do Sculk Demon. No último segundo
//   a Cegueira vanilla volta a cuidar da névoa, que se abre aos poucos. Assim como no Sculk Demon, só funciona com o
//   "Custom Fog Rendering" do BCLib desligado.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class IcarusClient {
    private static final float BLACKOUT_SIGHT = 4.0f;
    private static final int FADE_TICKS = 20;

    private IcarusClient() {}

    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            EntityRenderer<? extends Player> renderer = event.getSkin(skin);
            if (renderer instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new MetalWingsLayer(playerRenderer, event.getEntityModels()));
            }
        }
    }

    @SubscribeEvent
    public static void onRegisterClientExtensions(RegisterClientExtensionsEvent event) {
        event.registerMobEffect(new IClientMobEffectExtensions() {
            @Override
            public boolean isVisibleInInventory(MobEffectInstance instance) {
                return false;
            }

            @Override
            public boolean isVisibleInGui(MobEffectInstance instance) {
                return false;
            }
        }, IcarusRegistry.WET.get());
    }

    // LOWEST: depois de qualquer outro mod que mexa na névoa, para os 4 blocos serem a palavra final
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onRenderFog(ViewportEvent.RenderFog event) {
        LocalPlayer me = Minecraft.getInstance().player;
        // Lava e neve em pó têm névoa própria, mais curta, que vem antes da Cegueira no vanilla
        if (me == null || event.getType() == FogType.LAVA || event.getType() == FogType.POWDER_SNOW
                || !me.getAttributes().hasAttribute(IcarusRegistry.METAL_WINGS)
                || me.getAttributeValue(IcarusRegistry.METAL_WINGS) < 1) {
            return;
        }
        MobEffectInstance blindness = me.getEffect(MobEffects.BLINDNESS);
        if (blindness == null || (!blindness.isInfiniteDuration() && blindness.getDuration() < FADE_TICKS)) {
            return;
        }
        // Mesmas proporções da Cegueira vanilla (FogRenderer.BlindnessFogFunction), só com outra distância
        if (event.getMode() == FogRenderer.FogMode.FOG_SKY) {
            event.setNearPlaneDistance(0.0f);
            event.setFarPlaneDistance(BLACKOUT_SIGHT * 0.8f);
        } else {
            event.setNearPlaneDistance(BLACKOUT_SIGHT * 0.25f);
            event.setFarPlaneDistance(BLACKOUT_SIGHT);
        }
        event.setCanceled(true);
    }
}
