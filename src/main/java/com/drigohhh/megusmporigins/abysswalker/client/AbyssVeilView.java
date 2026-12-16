package com.drigohhh.megusmporigins.abysswalker.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.abysswalker.AbysswalkerRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

// Abyss Veil, lado do cliente: quem está no véu (tem o efeito megusmp_origins:abyss_veil, que o servidor sincroniza com o
// próprio jogador) vê o mundo puxado para o roxo, com partículas de portal (as do enderman) flutuando em volta, mas
// continua vendo os mobs e jogadores do outro lado. Liga e desliga o shader como o Fora do Rascunho (OutOfDraftView);
// cada um só mexe no seu próprio shader.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class AbyssVeilView {
    private static final ResourceLocation SHADER =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "shaders/post/abyss_veil.json");
    // Se o shader se perder (F3+T, troca de câmera), tenta de novo a cada segundo, não a cada tick
    private static final int SHADER_RETRY_TICKS = 20;
    private static final double AMBIENT_RADIUS = 6.0;

    private static int shaderRetry;

    private AbyssVeilView() {}

    private static boolean isLocalVeiled() {
        LocalPlayer me = Minecraft.getInstance().player;
        return me != null && me.hasEffect(AbysswalkerRegistry.ABYSS_VEIL);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        GameRenderer renderer = minecraft.gameRenderer;
        PostChain current = renderer.currentEffect();
        boolean ours = current != null && current.getName().equals(SHADER.toString());
        if (isLocalVeiled()) {
            if (!ours && shaderRetry-- <= 0) {
                renderer.loadEffect(SHADER);
                shaderRetry = SHADER_RETRY_TICKS;
            }
            ambientParticles(minecraft);
        } else {
            shaderRetry = 0;
            if (ours) {
                // Devolve o efeito que a câmera teria normalmente (creeper/aranha/enderman no espectador) ou nenhum
                renderer.checkEntityPostEffect(minecraft.getCameraEntity());
            }
        }
    }

    // Só no cliente de quem está no véu: os outros não veem nada disso
    private static void ambientParticles(Minecraft minecraft) {
        LocalPlayer me = minecraft.player;
        ClientLevel level = minecraft.level;
        if (me == null || level == null) {
            return;
        }
        RandomSource random = me.getRandom();
        for (int i = 0; i < 3; i++) {
            double x = me.getX() + (random.nextDouble() * 2 - 1) * AMBIENT_RADIUS;
            double y = me.getY() + random.nextDouble() * 3;
            double z = me.getZ() + (random.nextDouble() * 2 - 1) * AMBIENT_RADIUS;
            level.addParticle(ParticleTypes.PORTAL, x, y, z, (random.nextDouble() - 0.5) * 2, -random.nextDouble(),
                    (random.nextDouble() - 0.5) * 2);
        }
        if (random.nextInt(4) == 0) {
            double x = me.getX() + (random.nextDouble() * 2 - 1) * AMBIENT_RADIUS;
            double z = me.getZ() + (random.nextDouble() * 2 - 1) * AMBIENT_RADIUS;
            level.addParticle(ParticleTypes.REVERSE_PORTAL, x, me.getY() + random.nextDouble() * 2, z, 0, 0.02, 0);
        }
    }
}
