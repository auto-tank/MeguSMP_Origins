package com.drigohhh.megusmporigins.clowntown.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.clowntown.ScrambledControls;
import com.drigohhh.megusmporigins.registry.clowntown.ClownTownRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.extensions.common.IClientMobEffectExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

// Clown Town, lado do cliente: os desenhos dos presentes (GiftRenderer) e da bolha (SoapBubbleRenderer), e o WASD
// embaralhado (o efeito escondido megusmp_origins:scrambled_controls, com a ordem no nível, ver ScrambledControls): as teclas de
// movimento continuam as mesmas, só a direção que cada uma faz é trocada, então nada nas opções do jogador muda.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class ClownTownClient {
    private static final float SMALL_SHADOW = 0.4f;
    private static final float BIG_SHADOW = 0.7f;

    private ClownTownClient() {}

    @SubscribeEvent
    public static void registerEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ClownTownRegistry.BIG_GIFT.get(), context -> new GiftRenderer<>(context, BIG_SHADOW));
        event.registerEntityRenderer(ClownTownRegistry.SMALL_GIFT.get(),
                context -> new GiftRenderer<>(context, SMALL_SHADOW));
        event.registerEntityRenderer(ClownTownRegistry.SOAP_BUBBLE.get(), SoapBubbleRenderer::new);
    }

    // HIGH: antes dos outros (quem paralisa o jogador zera tudo depois e continua valendo)
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!(event.getEntity() instanceof LocalPlayer player) || player != Minecraft.getInstance().player) {
            return;
        }
        int order = ScrambledControls.orderOf(player);
        if (order == 0) {
            return;
        }
        Input input = event.getInput();
        boolean[] keys = {input.up, input.down, input.left, input.right};
        boolean[] directions = new boolean[4];
        for (int key = 0; key < keys.length; key++) {
            if (keys[key]) {
                directions[ScrambledControls.direction(order, key)] = true;
            }
        }
        input.up = directions[ScrambledControls.FORWARD];
        input.down = directions[ScrambledControls.BACK];
        input.left = directions[ScrambledControls.LEFT];
        input.right = directions[ScrambledControls.RIGHT];
        // A mesma conta do KeyboardInput (com a lentidão de quem está agachado)
        float scale = player.isMovingSlowly() ? (float) player.getAttributeValue(Attributes.SNEAKING_SPEED) : 1.0f;
        input.forwardImpulse = impulse(input.up, input.down) * scale;
        input.leftImpulse = impulse(input.left, input.right) * scale;
    }

    private static float impulse(boolean positive, boolean negative) {
        return positive == negative ? 0.0f : positive ? 1.0f : -1.0f;
    }

    // O efeito é só uma marca: sem ícone e sem linha no inventário (não há textura para ele)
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
        }, ClownTownRegistry.SCRAMBLED_CONTROLS.get());
    }
}
