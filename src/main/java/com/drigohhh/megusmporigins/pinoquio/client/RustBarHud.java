package com.drigohhh.megusmporigins.pinoquio.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.pinoquio.RustingBody;
import com.drigohhh.megusmporigins.registry.pinoquio.PinoquioRegistry;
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

// Minha boneca de lata bateu o nariz no chão, lado do cliente: a lubrificação aparece no lugar da fome (que o
// hide_hud_bar do NeoOrigins já esconde para o Pinóquio), com o mesmo tamanho e posição da fileira vanilla, como a barra
// de almas do Sculk Demon (SoulBarHud). Sem textura nova: o ícone é o lingote de cobre vanilla, e a barra é pintada com
// a cor do minério de ferro, puxando para a da ferrugem conforme esvazia.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class RustBarHud {
    private static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "rust_bar");

    // A fileira da fome tem 81 px (10 ícones de 9 a cada 8) e 10 de altura; o ícone ocupa 9, e a barra o resto
    private static final int ROW_WIDTH = 81;
    private static final int ROW_HEIGHT = 10;
    private static final int ICON_SIZE = 9;
    private static final int BAR_GAP = 1;
    private static final int BAR_HEIGHT = 5;
    // Moldura, fundo vazio, ferrugem (vazia) e minério de ferro (cheia)
    private static final int FRAME_COLOR = 0xFF1E1410;
    private static final int EMPTY_COLOR = 0xFF3A2A1E;
    private static final int RUST_COLOR = 0xFF8B3A0E;
    private static final int IRON_COLOR = 0xFFD8AF93;

    private RustBarHud() {}

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.FOOD_LEVEL, LAYER, RustBarHud::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        // Mesmas condições da fome vanilla: some no criativo, no espectador, com F1 e montado num animal com vida
        if (me == null || !RustingBody.hasRustingBody(me) || minecraft.options.hideGui || minecraft.gameMode == null
                || !minecraft.gameMode.canHurtPlayer()
                || (me.getVehicle() instanceof LivingEntity vehicle && vehicle.showVehicleHealth())) {
            return;
        }

        int left = graphics.guiWidth() / 2 + 91 - ROW_WIDTH;
        int top = graphics.guiHeight() - minecraft.gui.rightHeight;

        // O ícone de item (16x16) encolhido para o tamanho de um ícone da fome
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(left, top, 0);
        pose.scale(ICON_SIZE / 16.0f, ICON_SIZE / 16.0f, 1.0f);
        graphics.renderItem(new ItemStack(Items.COPPER_INGOT), 0, 0);
        pose.popPose();

        float fraction = (float) Mth.clamp(RustingBody.lubrication(me) / PinoquioRegistry.MAX_LUBRICATION, 0.0, 1.0);
        int barLeft = left + ICON_SIZE + BAR_GAP;
        int barTop = top + (ICON_SIZE - BAR_HEIGHT) / 2;
        int barRight = left + ROW_WIDTH;
        int barBottom = barTop + BAR_HEIGHT;
        graphics.fill(barLeft, barTop, barRight, barBottom, FRAME_COLOR);
        graphics.fill(barLeft + 1, barTop + 1, barRight - 1, barBottom - 1, EMPTY_COLOR);
        int filled = Math.round((barRight - barLeft - 2) * fraction);
        if (filled > 0) {
            graphics.fill(barLeft + 1, barTop + 1, barLeft + 1 + filled, barBottom - 1, lerpColor(fraction, RUST_COLOR, IRON_COLOR));
        }

        // Empurra para cima o que vem depois (bolhas de ar etc.), como a fome vanilla faz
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
