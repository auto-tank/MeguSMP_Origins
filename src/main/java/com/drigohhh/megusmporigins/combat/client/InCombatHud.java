package com.drigohhh.megusmporigins.combat.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.combat.InCombat;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import java.util.concurrent.ThreadLocalRandom;

// O letreiro do In-Combat (InCombat): a imagem grande na parte de cima da tela, abaixo da caixa do Jade e das barras de
// vida dos bosses (desce junto se houver muitas), pulsando enquanto o jogador está em combate. A cada vez que ele entra
// em combate sorteia qual letreiro aparece: o raro (SE FUDEU) com 1% de chance; para o jogador Uhox, o dele (SE MATA
// SUPER MARIO) com 5%; senão o normal (IN COMBAT). O sorteio vale até o combate acabar.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class InCombatHud {
    private static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "in_combat");

    // As imagens (textures/gui/in_combat, com blur no .mcmeta para ficarem lisas reduzidas) e o tamanho delas em pixels
    private record Logo(ResourceLocation texture, int width, int height) {
        Logo(String name, int width, int height) {
            this(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "textures/gui/in_combat/" + name + ".png"),
                    width, height);
        }
    }

    private static final Logo NORMAL = new Logo("normal", 870, 96);
    private static final Logo RARE = new Logo("rare", 816, 96);
    private static final Logo UHOX = new Logo("uhox", 1586, 96);
    private static final double RARE_CHANCE = 0.01;
    private static final String UHOX_NAME = "Uhox";
    private static final double UHOX_CHANCE = 0.05;

    // Altura do letreiro na tela (pixels da GUI); todas as imagens ficam com a mesma altura, então as letras têm o mesmo
    // tamanho. Nunca mais largo que MAX_WIDTH da tela (o do Uhox é comprido)
    private static final float HEIGHT = 20.0f;
    private static final float MAX_WIDTH = 0.9f;
    // Onde as barras de boss começam (BossHealthOverlay) e a folga entre elas e o letreiro
    private static final int BOSS_TOP = 12;
    private static final int GAP = 4;
    // Nunca acima de 15% da altura da tela: o topo fica para a caixa do Jade (o que se está olhando), que cobriria o letreiro
    private static final float MIN_TOP = 0.15f;

    // Onde terminou a última barra de boss desenhada neste quadro
    private static int bossBottom = BOSS_TOP;
    // O letreiro sorteado para o combate atual (null fora de combate)
    private static Logo current;

    private InCombatHud() {}

    // Logo depois das barras de boss, que acabaram de dizer até onde foram
    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.BOSS_OVERLAY, LAYER, InCombatHud::render);
    }

    @SubscribeEvent
    public static void onFrameStart(RenderGuiEvent.Pre event) {
        bossBottom = BOSS_TOP;
    }

    @SubscribeEvent
    public static void onBossBar(CustomizeGuiOverlayEvent.BossEventProgress event) {
        bossBottom = Math.max(bossBottom, event.getY() + event.getIncrement());
    }

    private static Logo roll(LocalPlayer me) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        if (UHOX_NAME.equalsIgnoreCase(me.getGameProfile().getName()) && random.nextDouble() < UHOX_CHANCE) {
            return UHOX;
        }
        return random.nextDouble() < RARE_CHANCE ? RARE : NORMAL;
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        // O sorteio acompanha o combate mesmo com a HUD escondida (F1)
        if (me == null || !InCombat.isInCombat(me)) {
            current = null;
            return;
        }
        if (current == null) {
            current = roll(me);
        }
        if (minecraft.options.hideGui) {
            return;
        }
        Logo logo = current;
        // Pulsa devagar entre 70% e 100% de opacidade
        float time = me.tickCount + deltaTracker.getGameTimeDeltaPartialTick(false);
        float alpha = 0.85f + 0.15f * Mth.sin(time * 0.15f);
        float scale = Math.min(HEIGHT / logo.height(), graphics.guiWidth() * MAX_WIDTH / logo.width());

        graphics.pose().pushPose();
        float top = Math.max(bossBottom + GAP, graphics.guiHeight() * MIN_TOP);
        graphics.pose().translate(graphics.guiWidth() / 2.0f, top, 0.0f);
        graphics.pose().scale(scale, scale, 1.0f);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.setColor(1.0f, 1.0f, 1.0f, alpha);
        graphics.blit(logo.texture(), -logo.width() / 2, 0, 0.0f, 0.0f, logo.width(), logo.height(),
                logo.width(), logo.height());
        graphics.setColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.disableBlend();
        graphics.pose().popPose();
    }
}
