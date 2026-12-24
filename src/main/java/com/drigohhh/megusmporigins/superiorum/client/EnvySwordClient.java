package com.drigohhh.megusmporigins.superiorum.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.item.superiorum.EnvySwordItem;
import com.drigohhh.megusmporigins.network.EnvySwordSlotPayload;
import com.drigohhh.megusmporigins.registry.superiorum.SuperiorUmRegistry;
import com.drigohhh.megusmporigins.superiorum.EnvySword;
import com.drigohhh.megusmporigins.superiorum.SuperiorUm;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;

// Superior Um, lado do cliente (o mesmo esquema do Dark Slayer, YamatoClient):
// - o espaço exclusivo da Espada da Inveja (a bainha): ao lado da hotbar, do lado esquerdo (depois da segunda mão quando
//   ela aparece ali, ou do indicador de ataque para canhotos), e na tela do inventário, à esquerda do painel (some com o
//   livro de receitas aberto). Desembainhada, ela aparece apagada ali (está na mão, na hotbar). Clicar no espaço na tela
//   do inventário saca ou embainha;
// - o modelo da espada: na bainha (propriedade megusmp_origins:sheathed) e, à noite, com as duas lâminas
//   (megusmp_origins:night, calculada aqui pelo relógio do mundo do cliente);
// - os desenhos: a bainha na cintura (EnvySwordHipLayer), a bússola do Hakkai Satsu, o corte do Ouroboros e o vórtice da
//   Lua Crescente do Céu. Os seis olhos na tela de quem é olhado ficam no SixEyesOverlay.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class EnvySwordClient {
    private static final ResourceLocation HUD_LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "envy_sword_slot");
    private static final ResourceLocation OFFHAND_LEFT = ResourceLocation.withDefaultNamespace("hud/hotbar_offhand_left");
    private static final ResourceLocation SHEATHED_PROPERTY = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "sheathed");
    private static final ResourceLocation NIGHT_PROPERTY = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "night");
    // Largura do desenho do espaço (o mesmo da segunda mão do vanilla)
    private static final int SLOT_WIDTH = 29;
    // O indicador de ataque na hotbar (à esquerda para canhotos) ocupa esse espaço
    private static final int ATTACK_INDICATOR_SHIFT = 26;
    private static final int DIM = 0xA0101010;
    // O contorno carmesim do espaço com a espada fora da bainha
    private static final int DRAWN_OUTLINE = 0xFFE0304A;

    // Espaço na tela do inventário: relativo ao canto do painel, à esquerda dele, na altura da segunda mão
    private static final int INV_SLOT_X = -23;
    private static final int INV_SLOT_Y = 61;

    @Nullable
    private static ItemStack sheathedIcon;

    private EnvySwordClient() {}

    // ===== Registros =====

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            ItemProperties.register(SuperiorUmRegistry.ENVY_SWORD.get(), SHEATHED_PROPERTY,
                    (stack, level, entity, seed) -> EnvySwordItem.isSheathed(stack) ? 1.0f : 0.0f);
            ItemProperties.register(SuperiorUmRegistry.ENVY_SWORD.get(), NIGHT_PROPERTY, (stack, level, entity, seed) -> {
                Level world = level != null ? level : entity != null ? entity.level() : Minecraft.getInstance().level;
                return world != null && SuperiorUm.isNight(world) ? 1.0f : 0.0f;
            });
        });
    }

    @SubscribeEvent
    public static void registerEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(SuperiorUmRegistry.BLOOD_COMPASS.get(), BloodCompassRenderer::new);
        event.registerEntityRenderer(SuperiorUmRegistry.MOON_SLASH.get(), MoonSlashRenderer::new);
        event.registerEntityRenderer(SuperiorUmRegistry.MOON_VORTEX.get(), MoonVortexRenderer::new);
    }

    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            EntityRenderer<? extends Player> renderer = event.getSkin(skin);
            if (renderer instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new EnvySwordHipLayer(playerRenderer, event.getContext().getItemRenderer()));
            }
        }
    }

    // A espada do servidor (EnvySwordSyncPayload), com os encantamentos e o nome da bigorna; vazia = a nova
    public static void setSheathed(ItemStack sword) {
        sheathedIcon = sword.isEmpty() ? null : sword;
    }

    private static ItemStack sheathedIcon() {
        if (sheathedIcon == null) {
            sheathedIcon = EnvySword.createSword(true);
        }
        return sheathedIcon;
    }

    private static boolean showSlot(@Nullable LocalPlayer me) {
        return me != null && !me.isSpectator() && SuperiorUm.isSuperiorUm(me);
    }

    // ===== O espaço ao lado da hotbar =====

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR, HUD_LAYER, EnvySwordClient::renderHud);
    }

    private static void renderHud(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (minecraft.options.hideGui || !showSlot(me) || minecraft.level == null) {
            return;
        }
        int x = graphics.guiWidth() / 2 - 91 - SLOT_WIDTH;
        if (me.getMainArm() == HumanoidArm.RIGHT) {
            // Destro: a segunda mão do vanilla aparece à esquerda quando tem item, e este espaço vai para depois dela
            if (!me.getOffhandItem().isEmpty()) {
                x -= SLOT_WIDTH;
            }
        } else if (minecraft.options.attackIndicator().get() == AttackIndicatorStatus.HOTBAR) {
            // Canhoto: o indicador de ataque na hotbar fica à esquerda
            x -= ATTACK_INDICATOR_SHIFT;
        }
        RenderSystem.enableBlend();
        graphics.blitSprite(OFFHAND_LEFT, x, graphics.guiHeight() - 23, SLOT_WIDTH, 24);
        RenderSystem.disableBlend();
        renderSlot(graphics, x + 3, graphics.guiHeight() - 19, me);
    }

    // A espada na bainha; fora dela (na mão), a bainha apagada com um contorno carmesim
    private static void renderSlot(GuiGraphics graphics, int x, int y, LocalPlayer me) {
        graphics.renderItem(sheathedIcon(), x, y);
        if (!EnvySword.isDrawn(me)) {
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
        // Um painel pequeno, como os do vanilla, com um espaço de item dentro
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
            if (screen.getMenu().getCarried().isEmpty()) {
                // Desembainhada, a descrição é a da espada na mão (com o "clique para embainhar")
                ItemStack shown = EnvySword.isDrawn(me) ? me.getMainHandItem() : sheathedIcon();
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
            PacketDistributor.sendToServer(EnvySwordSlotPayload.INSTANCE);
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
        }
    }

    private static boolean isOverSlot(InventoryScreen screen, double mouseX, double mouseY) {
        int x = screen.getGuiLeft() + INV_SLOT_X;
        int y = screen.getGuiTop() + INV_SLOT_Y;
        return mouseX >= x - 1 && mouseX < x + 17 && mouseY >= y - 1 && mouseY < y + 17;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.getConnection() == null) {
            sheathedIcon = null;
        }
    }
}
