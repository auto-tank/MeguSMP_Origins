package com.drigohhh.megusmporigins.monarca.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.monarca.Mimicry;
import com.drigohhh.megusmporigins.monarca.SpectralMist;
import com.drigohhh.megusmporigins.network.MimicrySlotPayload;
import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;

// A Mimicry do Monarca Evoluído, lado do cliente (no mesmo esquema da Yamato e da Arayashiki): o espaço exclusivo ao lado
// da hotbar e na tela do inventário (clique saca ou guarda, MimicrySlotPayload), só à vista na forma do Spectral Mist. Com
// ela na mão, o espaço fica apagado com um contorno ciano. Nas costas, a MimicryBackLayer.
// Registra também o desenho do corte (GreatSplitRenderer) e a tela da Utopia Evoluída (UtopiaScreen).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class MimicryClient {
    private static final ResourceLocation HUD_LAYER = MeguSMPOrigins.id("mimicry_slot");
    private static final ResourceLocation OFFHAND_LEFT = ResourceLocation.withDefaultNamespace("hud/hotbar_offhand_left");
    private static final int SLOT_WIDTH = 29;
    private static final int ATTACK_INDICATOR_SHIFT = 26;
    private static final int DIM = 0xA0101010;
    private static final int DRAWN_OUTLINE = 0xFF45E6F4;
    private static final int INV_SLOT_X = -23;
    private static final int INV_SLOT_Y = 61;

    @Nullable
    private static ItemStack blade;

    private MimicryClient() {}

    // A espada do servidor (MimicrySyncPayload); vazia = fora da forma
    public static void setBlade(ItemStack stack) {
        blade = stack.isEmpty() ? null : stack;
    }

    @Nullable
    static ItemStack blade() {
        return blade;
    }

    private static boolean showSlot(@Nullable LocalPlayer me) {
        return me != null && !me.isSpectator() && blade != null && SpectralMist.isInForm(me);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().getConnection() == null) {
            blade = null;
        }
    }

    @SubscribeEvent
    public static void registerEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(MonarcaRegistry.GREAT_SPLIT.get(), GreatSplitRenderer::new);
    }

    @SubscribeEvent
    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(MonarcaRegistry.EVOLVED_UTOPIA.get(), UtopiaScreen::new);
    }

    // ===== O espaço ao lado da hotbar =====

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR, HUD_LAYER, MimicryClient::renderHud);
    }

    private static void renderHud(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (minecraft.options.hideGui || !showSlot(me) || minecraft.level == null) {
            return;
        }
        int x = graphics.guiWidth() / 2 - 91 - SLOT_WIDTH;
        if (me.getMainArm() == HumanoidArm.RIGHT) {
            if (!me.getOffhandItem().isEmpty()) {
                x -= SLOT_WIDTH;
            }
        } else if (minecraft.options.attackIndicator().get() == AttackIndicatorStatus.HOTBAR) {
            x -= ATTACK_INDICATOR_SHIFT;
        }
        RenderSystem.enableBlend();
        graphics.blitSprite(OFFHAND_LEFT, x, graphics.guiHeight() - 23, SLOT_WIDTH, 24);
        RenderSystem.disableBlend();
        renderSlot(graphics, x + 3, graphics.guiHeight() - 19, me);
    }

    private static void renderSlot(GuiGraphics graphics, int x, int y, LocalPlayer me) {
        if (blade == null) {
            return;
        }
        graphics.renderItem(blade, x, y);
        if (!Mimicry.isDrawn(me)) {
            return;
        }
        graphics.pose().pushPose();
        graphics.pose().translate(0.0f, 0.0f, 200.0f);
        graphics.fill(x, y, x + 16, y + 16, DIM);
        graphics.renderOutline(x - 1, y - 1, 18, 18, DRAWN_OUTLINE);
        graphics.pose().popPose();
    }

    // ===== O espaço na tela do inventário =====

    @SubscribeEvent
    public static void onScreenRender(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof InventoryScreen screen) || screen.getRecipeBookComponent().isVisible()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (!showSlot(me)) {
            return;
        }
        GuiGraphics graphics = event.getGuiGraphics();
        int x = screen.getGuiLeft() + INV_SLOT_X;
        int y = screen.getGuiTop() + INV_SLOT_Y;
        graphics.fill(x - 4, y - 4, x + 20, y + 20, 0xFF000000);
        graphics.fill(x - 3, y - 3, x + 19, y + 19, 0xFFC6C6C6);
        graphics.fill(x - 3, y - 3, x + 18, y - 2, 0xFFFFFFFF);
        graphics.fill(x - 3, y - 3, x - 2, y + 18, 0xFFFFFFFF);
        graphics.fill(x - 2, y + 18, x + 19, y + 19, 0xFF555555);
        graphics.fill(x + 18, y - 2, x + 19, y + 19, 0xFF555555);
        graphics.fill(x - 1, y - 1, x + 17, y + 17, 0xFF373737);
        graphics.fill(x, y, x + 17, y + 17, 0xFFFFFFFF);
        graphics.fill(x, y, x + 16, y + 16, 0xFF8B8B8B);
        renderSlot(graphics, x, y, me);
        if (isOverSlot(screen, event.getMouseX(), event.getMouseY())) {
            graphics.pose().pushPose();
            graphics.pose().translate(0.0f, 0.0f, 250.0f);
            graphics.fill(x, y, x + 16, y + 16, 0x80FFFFFF);
            graphics.pose().popPose();
            if (screen.getMenu().getCarried().isEmpty() && blade != null) {
                graphics.renderTooltip(minecraft.font, blade, event.getMouseX(), event.getMouseY());
            }
        }
    }

    @SubscribeEvent
    public static void onMouseClick(ScreenEvent.MouseButtonPressed.Pre event) {
        if (!(event.getScreen() instanceof InventoryScreen screen) || screen.getRecipeBookComponent().isVisible()
                || event.getButton() != 0 || !showSlot(Minecraft.getInstance().player)
                || !isOverSlot(screen, event.getMouseX(), event.getMouseY())) {
            return;
        }
        event.setCanceled(true);
        if (screen.getMenu().getCarried().isEmpty()) {
            PacketDistributor.sendToServer(MimicrySlotPayload.INSTANCE);
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
        }
    }

    private static boolean isOverSlot(InventoryScreen screen, double mouseX, double mouseY) {
        int x = screen.getGuiLeft() + INV_SLOT_X;
        int y = screen.getGuiTop() + INV_SLOT_Y;
        return mouseX >= x - 1 && mouseX < x + 17 && mouseY >= y - 1 && mouseY < y + 17;
    }
}
