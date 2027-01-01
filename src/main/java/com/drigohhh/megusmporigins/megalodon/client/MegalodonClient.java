package com.drigohhh.megusmporigins.megalodon.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.fragmentodragao.client.DragonFragmentClient;
import com.drigohhh.megusmporigins.megalodon.Megalodon;
import com.drigohhh.megusmporigins.registry.megalodon.MegalodonRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.particle.SonicBoomParticle;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// O Megalodon no cliente: os anéis azuis dos Ecos Abissais (a partícula do sonic boom do Warden com a textura
// recolorida), as duas mãos para a frente enquanto ele dispara (a pose das garras do Fragmento de Dragão, seguindo a
// cabeça) e a flutuação na água
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class MegalodonClient {
    // A subida na água segurando o pulo, em blocos por tick
    private static final double RISE_SPEED = 0.2;

    private MegalodonClient() {}

    @SubscribeEvent
    public static void registerParticles(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(MegalodonRegistry.ABYSSAL_ECHO.get(), SonicBoomParticle.Provider::new);
    }

    // Os lugares nos ombros e na cabeça (SeaSeatEntity) são invisíveis: só quem está sentado aparece
    @SubscribeEvent
    public static void registerEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(MegalodonRegistry.SEA_SEAT.get(), NoopRenderer::new);
    }

    // Na água ele flutua sem precisar nadar (o corpo enorme afundava): parado, fica onde está; segurando o pulo, sobe;
    // agachado, desce como o vanilla. O movimento do próprio jogador é feito no cliente, então isso fica aqui, antes do
    // tick de movimento dele
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Pre event) {
        if (!(event.getEntity() instanceof LocalPlayer me) || me != Minecraft.getInstance().player
                || !Megalodon.isMegalodon(me) || !me.isInWater() || me.isSpectator() || me.getAbilities().flying
                || me.isAutoSpinAttack()) {
            return;
        }
        Vec3 motion = me.getDeltaMovement();
        if (me.input.jumping) {
            me.setDeltaMovement(motion.x, Math.max(motion.y, RISE_SPEED), motion.z);
        } else if (!me.input.shiftKeyDown && me.isUnderWater() && motion.y < 0) {
            me.setDeltaMovement(motion.x, 0.0, motion.z);
        }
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
