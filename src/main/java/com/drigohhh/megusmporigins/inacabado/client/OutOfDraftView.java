package com.drigohhh.megusmporigins.inacabado.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.pinoquio.ClockworkBody;
import com.drigohhh.megusmporigins.registry.inacabado.InacabadoRegistry;
import com.drigohhh.megusmporigins.weaponmaster.Rendezvous;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;

// Fora do Rascunho, lado do cliente: quem está fora (tem o efeito megusmp_origins:out_of_draft, que o servidor sincroniza com
// o próprio jogador) vê o mundo em preto e branco e não ouve os mobs. Quem some de vista é decidido no servidor pelos
// powers prevent_entity_render do NeoOrigins (ver OutOfDraft).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class OutOfDraftView {
    private static final ResourceLocation SHADER =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "shaders/post/monochrome.json");
    // Se o shader se perder (F3+T, troca de câmera), tenta de novo a cada segundo, não a cada tick
    private static final int SHADER_RETRY_TICKS = 20;

    private static int shaderRetry;

    private OutOfDraftView() {}

    private static boolean isLocalOut() {
        LocalPlayer me = Minecraft.getInstance().player;
        return me != null && me.hasEffect(InacabadoRegistry.OUT_OF_DRAFT);
    }

    // O mesmo preto e branco vale para o Pinóquio petrificado e para o Weapon Master caído (Magnum Opus: Rendezvous). Um
    // lugar só liga e desliga o shader, para um não desligar o do outro; para quem não é dessas origins as outras
    // condições são sempre falsas.
    private static boolean wantsMonochrome() {
        LocalPlayer me = Minecraft.getInstance().player;
        return isLocalOut() || (me != null && (ClockworkBody.isPetrified(me) || Rendezvous.isFrozen(me)));
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        GameRenderer renderer = minecraft.gameRenderer;
        PostChain current = renderer.currentEffect();
        boolean ours = current != null && current.getName().equals(SHADER.toString());
        if (wantsMonochrome()) {
            if (!ours && shaderRetry-- <= 0) {
                renderer.loadEffect(SHADER);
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

    // No outro lado não existe mais ninguém para fazer barulho
    @SubscribeEvent
    public static void onPlaySound(PlaySoundEvent event) {
        if (event.getSound() != null && isLocalOut()) {
            SoundSource source = event.getSound().getSource();
            if (source == SoundSource.HOSTILE || source == SoundSource.NEUTRAL) {
                event.setSound(null);
            }
        }
    }
}
