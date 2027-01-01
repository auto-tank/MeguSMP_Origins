package com.drigohhh.megusmporigins.pinoquio.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.pinoquio.PainBar;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

// A Barra de Dor do Pinóquio Evoluído (PainBar), na fileira de cima da lubrificação (RustBarHud), com o mesmo tamanho:
// o ícone é o Pó de Redstone vanilla (o Órgão P é 3D e não foi feito para aparecer tão pequeno) e a barra é pintada em
// vermelho-escuro (sem textura nova). Cheia (a Forma Verdadeira liberada), ela pulsa.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class PainBarHud {
    private static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "pain_bar");

    // Mesmas medidas da RustBarHud
    private static final int ROW_WIDTH = 81;
    private static final int ROW_HEIGHT = 10;
    private static final int ICON_SIZE = 9;
    private static final int BAR_GAP = 1;
    private static final int BAR_HEIGHT = 5;
    private static final int FRAME_COLOR = 0xFF140606;
    private static final int EMPTY_COLOR = 0xFF2E0E0E;
    private static final int PAIN_COLOR = 0xFF8E1616;
    private static final int FULL_COLOR = 0xFFE03030;

    private PainBarHud() {}

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.FOOD_LEVEL, LAYER, PainBarHud::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        // Mesmas condições da fome vanilla: some no criativo, no espectador, com F1 e montado num animal com vida
        if (me == null || !PainBar.isEvolved(me) || minecraft.options.hideGui || minecraft.gameMode == null
                || !minecraft.gameMode.canHurtPlayer()
                || (me.getVehicle() instanceof LivingEntity vehicle && vehicle.showVehicleHealth())) {
            return;
        }

        int left = graphics.guiWidth() / 2 + 91 - ROW_WIDTH;
        int top = graphics.guiHeight() - minecraft.gui.rightHeight;
        // O Pó de Redstone (16x16) encolhido para o tamanho de um ícone da fome
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(left, top, 0);
        pose.scale(ICON_SIZE / 16.0f, ICON_SIZE / 16.0f, 1.0f);
        graphics.renderItem(new ItemStack(Items.REDSTONE), 0, 0);
        pose.popPose();
        int barLeft = left + ICON_SIZE + BAR_GAP;
        int barTop = top + (ICON_SIZE - BAR_HEIGHT) / 2;


        float fraction = (float) Mth.clamp(PainBar.pain(me) / PainBar.MAX, 0.0, 1.0);
        int barRight = left + ROW_WIDTH;
        int barBottom = barTop + BAR_HEIGHT;
        graphics.fill(barLeft, barTop, barRight, barBottom, FRAME_COLOR);
        graphics.fill(barLeft + 1, barTop + 1, barRight - 1, barBottom - 1, EMPTY_COLOR);
        int filled = Math.round((barRight - barLeft - 2) * fraction);
        if (filled > 0) {
            int color = PAIN_COLOR;
            if (fraction >= 1.0f) {
                float time = me.tickCount + deltaTracker.getGameTimeDeltaPartialTick(false);
                color = lerpColor(0.5f + 0.5f * Mth.sin(time * 0.25f), PAIN_COLOR, FULL_COLOR);
            }
            graphics.fill(barLeft + 1, barTop + 1, barLeft + 1 + filled, barBottom - 1, color);
        }

        // Empurra para cima o que vem depois, como a fome vanilla faz
        minecraft.gui.rightHeight += ROW_HEIGHT;
    }

    private static int lerpColor(float delta, int from, int to) {
        int a = Mth.lerpInt(delta, from >>> 24, to >>> 24);
        int r = Mth.lerpInt(delta, (from >> 16) & 0xFF, (to >> 16) & 0xFF);
        int g = Mth.lerpInt(delta, (from >> 8) & 0xFF, (to >> 8) & 0xFF);
        int b = Mth.lerpInt(delta, from & 0xFF, to & 0xFF);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
