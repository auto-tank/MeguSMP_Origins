package com.drigohhh.megusmporigins.sculkdemon.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.sculkdemon.KeenHearing;
import com.drigohhh.megusmporigins.sculkdemon.SubterraneanHaunt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

// Olhos atrofiados, lado do cliente.
// Névoa: a Cegueira vanilla (que esconde o céu e é a que os shaders do Iris entendem) fica em 5 blocos; aqui ela vai
// para 7, compensando a altura do Sculk Demon. Só funciona com o "Custom Fog Rendering" do BCLib desligado: ligado,
// o BCLib monta a névoa antes deste evento existir e a distância fica a dele.
// Corrida: a Cegueira só impede COMEÇAR a correr (quem já corre continua), então com a tecla de correr apertada e as
// demais condições vanilla atendidas a corrida é ligada aqui. O duplo toque no W continua sem funcionar: ele depende
// de um contador interno do LocalPlayer (precisaria de mixin).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class AtrophiedEyesClient {
    private static final float SIGHT_RANGE = 7.0f;
    // Submerso num tapete de sculk (Assombração Subterrânea) a visão se expande
    private static final float SCULK_SIGHT_RANGE = 32.0f;
    // Mesmo limite do vanilla para começar a correr (LocalPlayer.hasEnoughImpulseToStartSprinting)
    private static final float SPRINT_IMPULSE = 0.8f;
    private static final float SPRINT_MIN_FOOD = 6.0f;

    private AtrophiedEyesClient() {}

    private static boolean isAtrophied(LocalPlayer me) {
        return me != null && me.hasEffect(MobEffects.BLINDNESS) && KeenHearing.hasKeenHearing(me);
    }

    // LOWEST: depois de qualquer outro mod que mexa na névoa, para os 7 blocos serem a palavra final
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onRenderFog(ViewportEvent.RenderFog event) {
        LocalPlayer me = Minecraft.getInstance().player;
        // Lava e neve em pó têm névoa própria, mais curta, que vem antes da Cegueira no vanilla
        if (!isAtrophied(me) || event.getType() == FogType.LAVA || event.getType() == FogType.POWDER_SNOW) {
            return;
        }
        float range = SubterraneanHaunt.burrowLevel(me) >= 2 ? SCULK_SIGHT_RANGE : SIGHT_RANGE;
        // Mesmas proporções da Cegueira vanilla (FogRenderer.BlindnessFogFunction), só com outra distância
        if (event.getMode() == FogRenderer.FogMode.FOG_SKY) {
            event.setNearPlaneDistance(0.0f);
            event.setFarPlaneDistance(range * 0.8f);
        } else {
            event.setNearPlaneDistance(range * 0.25f);
            event.setFarPlaneDistance(range);
        }
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        // Submerso (rastejando) não se corre: a Assombração Subterrânea já cuida da velocidade
        if (me == null || me.isSprinting() || !minecraft.options.keySprint.isDown() || !isAtrophied(me)
                || SubterraneanHaunt.isBurrowed(me)) {
            return;
        }
        if (canStartSprintingIgnoringBlindness(me)) {
            me.setSprinting(true);
        }
    }

    // LocalPlayer.canStartSprinting e o caminho da tecla de correr do aiStep, sem a checagem da Cegueira
    private static boolean canStartSprintingIgnoringBlindness(LocalPlayer me) {
        boolean enoughImpulse = me.isUnderWater() ? me.input.hasForwardImpulse() : me.input.forwardImpulse >= SPRINT_IMPULSE;
        boolean enoughFood = me.getFoodData().getFoodLevel() > SPRINT_MIN_FOOD || me.mayFly();
        boolean fluidOk = !me.isInWater() || me.isUnderWater();
        return enoughImpulse && enoughFood && fluidOk
                && !me.isUsingItem()
                && !me.isPassenger()
                && !me.isFallFlying();
    }
}
