package com.drigohhh.megusmporigins.megalodon.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.fragmentodragao.client.DragonFragmentClient;
import com.drigohhh.megusmporigins.registry.megalodon.MegalodonRegistry;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.particle.SonicBoomParticle;
import net.minecraft.client.player.AbstractClientPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

// O Megalodon no cliente: os anéis azuis dos Ecos Abissais (a partícula do sonic boom do Warden com a textura
// recolorida) e as duas mãos para a frente enquanto ele dispara (a pose das garras do Fragmento de Dragão, seguindo a
// cabeça)
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class MegalodonClient {
    private MegalodonClient() {}

    @SubscribeEvent
    public static void registerParticles(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(MegalodonRegistry.ABYSSAL_ECHO.get(), SonicBoomParticle.Provider::new);
    }

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (event.getEntity().getAttributeValue(MegalodonRegistry.ECHO_CASTING) <= 0) {
            return;
        }
        PlayerModel<AbstractClientPlayer> model = event.getRenderer().getModel();
        HumanoidModel.ArmPose pose = DragonFragmentClient.GRIP_POSE.getValue();
        model.rightArmPose = pose;
        model.leftArmPose = pose;
    }
}
