package com.drigohhh.megusmporigins.ygvar.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.elderdragon.client.IgnidracoClient;
import com.drigohhh.megusmporigins.network.YgvarSlotClickPayload;
import com.drigohhh.megusmporigins.registry.itens.ItensRegistry;
import com.drigohhh.megusmporigins.ygvar.YgvarSlot;
import com.drigohhh.megusmporigins.ygvar.YgvarSlotView;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

// O espaço do Cristal de Ygvar na tela do inventário (ver YgvarSlot): à esquerda do painel, logo abaixo do espaço da
// Ignidraco (o mesmo painel, IgnidracoClient.drawSlotPanel), e some com o livro de receitas aberto, como ele. No
// criativo, aparece na aba do inventário (a do baú), no mesmo lugar em relação ao painel. Vazio, o
// cristal aparece apagado. Clique solta 1 cristal; Shift + clique solta todos; Q com o mouse em cima solta 1 e Ctrl + Q
// todos (YgvarSlotClickPayload). Só aparece para quem tem o atributo megusmp_origins:ygvar_slot (tem origin).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class YgvarSlotClient {
    // Relativo ao canto do painel: a mesma coluna do espaço da Ignidraco (-23, 61), uma linha (24) abaixo
    private static final int INV_SLOT_X = -23;
    private static final int INV_SLOT_Y = 85;
    private static final int DIM = 0xA08B8B8B;

    private YgvarSlotClient() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().getConnection() == null) {
            YgvarSlotView.set(0);
        }
    }

    private static boolean showSlot(@Nullable LocalPlayer me) {
        return me != null && !me.isSpectator() && YgvarSlot.hasSlot(me);
    }

    @SubscribeEvent
    public static void onScreenRender(ScreenEvent.Render.Post event) {
        AbstractContainerScreen<?> screen = slotScreen(event.getScreen());
        Minecraft minecraft = Minecraft.getInstance();
        if (screen == null || !showSlot(minecraft.player)) {
            return;
        }
        GuiGraphics graphics = event.getGuiGraphics();
        int x = screen.getGuiLeft() + INV_SLOT_X;
        int y = screen.getGuiTop() + INV_SLOT_Y;
        IgnidracoClient.drawSlotPanel(graphics, x, y);
        int count = YgvarSlotView.count();
        ItemStack crystal = new ItemStack(ItensRegistry.YGVAR_CRYSTAL.get(), Math.max(1, count));
        graphics.renderItem(crystal, x, y);
        if (count > 0) {
            graphics.renderItemDecorations(minecraft.font, crystal, x, y);
        } else {
            graphics.pose().pushPose();
            graphics.pose().translate(0.0f, 0.0f, 200.0f);
            graphics.fill(x, y, x + 16, y + 16, DIM);
            graphics.pose().popPose();
        }
        if (isOverSlot(screen, event.getMouseX(), event.getMouseY())) {
            graphics.pose().pushPose();
            graphics.pose().translate(0.0f, 0.0f, 250.0f);
            graphics.fill(x, y, x + 16, y + 16, 0x80FFFFFF);
            graphics.pose().popPose();
            if (screen.getMenu().getCarried().isEmpty()) {
                graphics.renderComponentTooltip(minecraft.font, tooltip(count), event.getMouseX(), event.getMouseY());
            }
        }
    }

    private static List<Component> tooltip(int count) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("gui.megusmp_origins.ygvar_slot.title").withStyle(ChatFormatting.LIGHT_PURPLE));
        lines.add(Component.translatable("gui.megusmp_origins.ygvar_slot.count", count, YgvarSlot.MAX)
                .withStyle(ChatFormatting.GRAY));
        if (count > 0) {
            lines.add(Component.translatable("gui.megusmp_origins.ygvar_slot.drop").withStyle(ChatFormatting.DARK_GRAY));
        }
        return lines;
    }

    @SubscribeEvent
    public static void onMouseClick(ScreenEvent.MouseButtonPressed.Pre event) {
        AbstractContainerScreen<?> screen = slotScreen(event.getScreen());
        if (screen == null || event.getButton() != 0 || !showSlot(Minecraft.getInstance().player)
                || !isOverSlot(screen, event.getMouseX(), event.getMouseY())) {
            return;
        }
        event.setCanceled(true);
        if (screen.getMenu().getCarried().isEmpty()) {
            drop(Screen.hasShiftDown());
        }
    }

    // Q com o mouse em cima do espaço, como num slot do vanilla
    @SubscribeEvent
    public static void onKeyPressed(ScreenEvent.KeyPressed.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        AbstractContainerScreen<?> screen = slotScreen(event.getScreen());
        if (screen == null || !minecraft.options.keyDrop.matches(event.getKeyCode(), event.getScanCode())
                || !showSlot(minecraft.player)) {
            return;
        }
        double mouseX = minecraft.mouseHandler.xpos() * minecraft.getWindow().getGuiScaledWidth()
                / minecraft.getWindow().getScreenWidth();
        double mouseY = minecraft.mouseHandler.ypos() * minecraft.getWindow().getGuiScaledHeight()
                / minecraft.getWindow().getScreenHeight();
        if (!isOverSlot(screen, mouseX, mouseY)) {
            return;
        }
        event.setCanceled(true);
        if (screen.getMenu().getCarried().isEmpty()) {
            drop(Screen.hasControlDown());
        }
    }

    private static void drop(boolean all) {
        if (YgvarSlotView.count() <= 0) {
            return;
        }
        PacketDistributor.sendToServer(new YgvarSlotClickPayload(all));
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
    }

    // A tela em que o espaço aparece: o inventário (sem o livro de receitas aberto) ou a aba do inventário do criativo
    @Nullable
    private static AbstractContainerScreen<?> slotScreen(Screen screen) {
        if (screen instanceof InventoryScreen inventory) {
            return inventory.getRecipeBookComponent().isVisible() ? null : inventory;
        }
        if (screen instanceof CreativeModeInventoryScreen creative) {
            return creative.isInventoryOpen() ? creative : null;
        }
        return null;
    }

    private static boolean isOverSlot(AbstractContainerScreen<?> screen, double mouseX, double mouseY) {
        int x = screen.getGuiLeft() + INV_SLOT_X;
        int y = screen.getGuiTop() + INV_SLOT_Y;
        return mouseX >= x - 1 && mouseX < x + 17 && mouseY >= y - 1 && mouseY < y + 17;
    }
}
