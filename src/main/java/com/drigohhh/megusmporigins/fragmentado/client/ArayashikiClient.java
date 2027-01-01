package com.drigohhh.megusmporigins.fragmentado.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.fragmentado.FragmentedRemainsEntity;
import com.drigohhh.megusmporigins.fragmentado.Arayashiki;
import com.drigohhh.megusmporigins.item.fragmentado.ArayashikiItem;
import com.drigohhh.megusmporigins.network.ArayashikiSlotPayload;
import com.drigohhh.megusmporigins.registry.fragmentado.FragmentadoRegistry;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.extensions.common.IClientMobEffectExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;

// A Arayashiki, lado do cliente (no mesmo esquema da Yamato, YamatoClient):
// - o espaço exclusivo ao lado da hotbar e na tela do inventário (clique saca ou guarda, ArayashikiSlotPayload). Fora
//   do espaço (na mão), ele fica apagado com um contorno azul-claro; desembainhada, o contorno fica branco;
// - o modelo troca para só a lâmina quando ela está desembainhada (a propriedade megusmp_origins:unsheathed), e ela
//   aparece na cintura (ArayashikiHipLayer);
// - os restos de quem foi fragmentado (FragmentedRemainsRenderer), escondendo o corpo caído da vítima enquanto isso;
// - o ícone do Defragmentation é o da Má Sorte vanilla (sem textura nova).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class ArayashikiClient {
    private static final ResourceLocation HUD_LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "arayashiki_slot");
    private static final ResourceLocation OFFHAND_LEFT = ResourceLocation.withDefaultNamespace("hud/hotbar_offhand_left");
    private static final ResourceLocation UNSHEATHED_PROPERTY =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "unsheathed");
    private static final int SLOT_WIDTH = 29;
    private static final int ATTACK_INDICATOR_SHIFT = 26;
    private static final int DIM = 0xA0101010;
    private static final int DRAWN_OUTLINE = 0xFF9FD8FF;
    private static final int UNSHEATHED_OUTLINE = 0xFFFFFFFF;
    private static final int INV_SLOT_X = -23;
    private static final int INV_SLOT_Y = 61;

    @Nullable
    private static ItemStack blade;

    private ArayashikiClient() {}

    // A espada do servidor (ArayashikiSyncPayload); vazia = não é Evoluído
    public static void setBlade(ItemStack stack) {
        blade = stack.isEmpty() ? null : stack;
    }

    @Nullable
    public static ItemStack blade() {
        return blade;
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ItemProperties.register(FragmentadoRegistry.ARAYASHIKI.get(), UNSHEATHED_PROPERTY,
                (stack, level, entity, seed) -> ArayashikiItem.isUnsheathed(stack) ? 1.0f : 0.0f));
    }

    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            EntityRenderer<? extends Player> renderer = event.getSkin(skin);
            if (renderer instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new ArayashikiHipLayer(playerRenderer, event.getContext().getItemRenderer()));
            }
        }
    }

    private static boolean showSlot(@Nullable LocalPlayer me) {
        return me != null && !me.isSpectator() && blade != null && Arayashiki.isEvolved(me);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().getConnection() == null) {
            blade = null;
        }
    }

    @SubscribeEvent
    public static void registerEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(FragmentadoRegistry.FRAGMENTED_REMAINS.get(), FragmentedRemainsRenderer::new);
    }

    // ===== O espaço ao lado da hotbar =====

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR, HUD_LAYER, ArayashikiClient::renderHud);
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
        if (!Arayashiki.isDrawn(me)) {
            return;
        }
        graphics.pose().pushPose();
        graphics.pose().translate(0.0f, 0.0f, 200.0f);
        graphics.fill(x, y, x + 16, y + 16, DIM);
        graphics.renderOutline(x - 1, y - 1, 18, 18, Arayashiki.isUnsheathed(me) ? UNSHEATHED_OUTLINE : DRAWN_OUTLINE);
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
                ItemStack shown = Arayashiki.isDrawn(me) ? me.getMainHandItem() : blade;
                graphics.renderTooltip(minecraft.font, shown, event.getMouseX(), event.getMouseY());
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
            PacketDistributor.sendToServer(ArayashikiSlotPayload.INSTANCE);
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
        }
    }

    private static boolean isOverSlot(InventoryScreen screen, double mouseX, double mouseY) {
        int x = screen.getGuiLeft() + INV_SLOT_X;
        int y = screen.getGuiTop() + INV_SLOT_Y;
        return mouseX >= x - 1 && mouseX < x + 17 && mouseY >= y - 1 && mouseY < y + 17;
    }

    // ===== Os restos =====

    // O corpo caído de quem foi fragmentado não aparece: só os pedaços (HIGH, antes dos outros desenhos)
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        Player player = event.getEntity();
        if (player.isDeadOrDying() && !player.level().getEntitiesOfClass(FragmentedRemainsEntity.class,
                player.getBoundingBox().inflate(2.0), remains -> remains.victim().filter(player.getUUID()::equals).isPresent())
                .isEmpty()) {
            event.setCanceled(true);
        }
    }

    // ===== O ícone do Defragmentation =====

    @SubscribeEvent
    public static void onRegisterClientExtensions(RegisterClientExtensionsEvent event) {
        event.registerMobEffect(new IClientMobEffectExtensions() {
            @Override
            public boolean renderInventoryIcon(MobEffectInstance instance, EffectRenderingInventoryScreen<?> screen,
                                               GuiGraphics graphics, int x, int y, int blitOffset) {
                graphics.blit(x, y + 7, blitOffset, 18, 18, icon());
                return true;
            }

            @Override
            public boolean renderGuiIcon(MobEffectInstance instance, Gui gui, GuiGraphics graphics, int x, int y,
                                         float z, float alpha) {
                graphics.setColor(1.0f, 1.0f, 1.0f, alpha);
                graphics.blit(x + 3, y + 3, 0, 18, 18, icon());
                graphics.setColor(1.0f, 1.0f, 1.0f, 1.0f);
                return true;
            }
        }, FragmentadoRegistry.DEFRAGMENTATION.get());
    }

    private static TextureAtlasSprite icon() {
        return Minecraft.getInstance().getMobEffectTextures().get(MobEffects.UNLUCK);
    }
}
