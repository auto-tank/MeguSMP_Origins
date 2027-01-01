package com.drigohhh.megusmporigins.elderdragon.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.elderdragon.Ignidraco;
import com.drigohhh.megusmporigins.elderdragon.IgnidracoView;
import com.drigohhh.megusmporigins.entity.elderdragon.ThrownIgnidracoEntity;
import com.drigohhh.megusmporigins.network.IgnidracoSlotPayload;
import com.drigohhh.megusmporigins.network.IgnidracoSyncPayload;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;

// Chooser of the Elder Dragon, lado do cliente:
// - o espaço exclusivo da Ignidraco (o estado vem do IgnidracoSyncPayload): ao lado da hotbar, do lado
//   esquerdo (depois da segunda mão quando ela aparece ali, ou do indicador de ataque para canhotos), e na tela do
//   inventário, à esquerda do painel (some com o livro de receitas aberto). Fora do espaço (na mão ou arremessada) a
//   lança aparece apagada; cravada, uma barra laranja mostra o tempo que falta para ela voltar sozinha (a janela do
//   puxão). Clicar no espaço na tela do inventário saca ou guarda a lança;
// - o puxão até a lança cravada: o movimento do jogador é do cliente, então é aqui que ele voa até ela (o servidor só
//   liga o puxão na lança, ver ThrownIgnidracoEntity);
// - a forma dracônica (DragonFormLayer) e a Ignidraco nas costas quando guardada (IgnidracoBackLayer) no desenho dos dois
//   tipos de jogador (braço largo e fino).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class IgnidracoClient {
    private static final ResourceLocation HUD_LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "ignidraco_slot");
    private static final ResourceLocation OFFHAND_LEFT = ResourceLocation.withDefaultNamespace("hud/hotbar_offhand_left");
    // Largura do desenho do espaço (o mesmo da segunda mão do vanilla)
    private static final int SLOT_WIDTH = 29;
    // O indicador de ataque na hotbar (à esquerda para canhotos) ocupa esse espaço
    private static final int ATTACK_INDICATOR_SHIFT = 26;
    private static final int DIM = 0xA0101010;
    private static final int WINDOW_BAR = 0xFFFF8A1A;

    // Espaço na tela do inventário: relativo ao canto do painel, à esquerda dele, na altura da segunda mão
    private static final int INV_SLOT_X = -23;
    private static final int INV_SLOT_Y = 61;

    // Velocidade guardada no fim do puxão (para não sair voando depois de chegar)
    private static final double PULL_END_DAMPING = 0.15;
    private static boolean wasPulled;

    private IgnidracoClient() {}

    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            EntityRenderer<? extends Player> renderer = event.getSkin(skin);
            if (renderer instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new DragonFormLayer(playerRenderer));
                playerRenderer.addLayer(new IgnidracoBackLayer(playerRenderer, event.getContext().getItemRenderer()));
            }
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().getConnection() == null) {
            IgnidracoView.reset();
            wasPulled = false;
        }
    }

    private static boolean showSlot(@Nullable LocalPlayer me) {
        return me != null && !me.isSpectator() && !IgnidracoView.spear().isEmpty() && Ignidraco.isChooser(me);
    }

    // ===== O espaço ao lado da hotbar =====

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR, HUD_LAYER, IgnidracoClient::renderHud);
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
        renderSlot(graphics, x + 3, graphics.guiHeight() - 19, minecraft, deltaTracker);
    }

    // A lança no espaço: inteira em casa, apagada fora dele e, cravada, com a barra da janela do puxão
    private static void renderSlot(GuiGraphics graphics, int x, int y, Minecraft minecraft, DeltaTracker deltaTracker) {
        ItemStack spear = IgnidracoView.spear();
        byte state = IgnidracoView.state();
        graphics.renderItem(spear, x, y);
        if (state == IgnidracoSyncPayload.HOME) {
            return;
        }
        graphics.pose().pushPose();
        graphics.pose().translate(0.0f, 0.0f, 200.0f);
        graphics.fill(x, y, x + 16, y + 16, DIM);
        if (state == IgnidracoSyncPayload.STUCK && minecraft.level != null) {
            float left = IgnidracoView.stuckUntil() - minecraft.level.getGameTime()
                    - deltaTracker.getGameTimeDeltaPartialTick(false);
            float progress = Mth.clamp(left / ThrownIgnidracoEntity.STUCK_TICKS, 0.0f, 1.0f);
            graphics.fill(x, y + 14, x + 16, y + 16, 0xFF000000);
            graphics.fill(x, y + 14, x + Math.round(16 * progress), y + 15, WINDOW_BAR);
            graphics.renderOutline(x - 1, y - 1, 18, 18, WINDOW_BAR);
        }
        graphics.pose().popPose();
    }

    // ===== O espaço na tela do inventário =====

    @SubscribeEvent
    public static void onScreenRender(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof InventoryScreen screen) || screen.getRecipeBookComponent().isVisible()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (!showSlot(minecraft.player)) {
            return;
        }
        GuiGraphics graphics = event.getGuiGraphics();
        int x = screen.getGuiLeft() + INV_SLOT_X;
        int y = screen.getGuiTop() + INV_SLOT_Y;
        drawSlotPanel(graphics, x, y);
        renderSlot(graphics, x, y, minecraft, minecraft.getTimer());
        if (isOverSlot(screen, event.getMouseX(), event.getMouseY())) {
            graphics.pose().pushPose();
            graphics.pose().translate(0.0f, 0.0f, 250.0f);
            graphics.fill(x, y, x + 16, y + 16, 0x80FFFFFF);
            graphics.pose().popPose();
            if (screen.getMenu().getCarried().isEmpty()) {
                graphics.renderTooltip(minecraft.font, IgnidracoView.spear(), event.getMouseX(), event.getMouseY());
            }
        }
    }

    // Um painel pequeno, como os do vanilla, com um espaço de item dentro (x, y = canto do item). Também usado pelo
    // espaço do Cristal de Ygvar (YgvarSlotClient), logo abaixo deste
    public static void drawSlotPanel(GuiGraphics graphics, int x, int y) {
        graphics.fill(x - 4, y - 4, x + 20, y + 20, 0xFF000000);
        graphics.fill(x - 3, y - 3, x + 19, y + 19, 0xFFC6C6C6);
        graphics.fill(x - 3, y - 3, x + 18, y - 2, 0xFFFFFFFF);
        graphics.fill(x - 3, y - 3, x - 2, y + 18, 0xFFFFFFFF);
        graphics.fill(x - 2, y + 18, x + 19, y + 19, 0xFF555555);
        graphics.fill(x + 18, y - 2, x + 19, y + 19, 0xFF555555);
        graphics.fill(x - 1, y - 1, x + 17, y + 17, 0xFF373737);
        graphics.fill(x, y, x + 17, y + 17, 0xFFFFFFFF);
        graphics.fill(x, y, x + 16, y + 16, 0xFF8B8B8B);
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
            PacketDistributor.sendToServer(IgnidracoSlotPayload.INSTANCE);
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
        }
    }

    private static boolean isOverSlot(InventoryScreen screen, double mouseX, double mouseY) {
        int x = screen.getGuiLeft() + INV_SLOT_X;
        int y = screen.getGuiTop() + INV_SLOT_Y;
        return mouseX >= x - 1 && mouseX < x + 17 && mouseY >= y - 1 && mouseY < y + 17;
    }

    // ===== O puxão =====

    // Antes do movimento do tick: voa reto até a lança, ignorando as teclas de movimento, e desacelera perto dela
    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!(event.getEntity() instanceof LocalPlayer me) || me != Minecraft.getInstance().player) {
            return;
        }
        ThrownIgnidracoEntity spear = me.isPassenger() || me.isSpectator() ? null : pullingSpear(me);
        if (spear == null) {
            if (wasPulled) {
                wasPulled = false;
                me.setDeltaMovement(me.getDeltaMovement().scale(PULL_END_DAMPING));
            }
            return;
        }
        wasPulled = true;
        Input input = event.getInput();
        input.forwardImpulse = 0.0f;
        input.leftImpulse = 0.0f;
        input.up = false;
        input.down = false;
        input.left = false;
        input.right = false;
        input.jumping = false;
        input.shiftKeyDown = false;
        Vec3 delta = spear.position().subtract(me.position().add(0.0, me.getBbHeight() * 0.5, 0.0));
        double distance = delta.length();
        if (distance < 0.5) {
            me.setDeltaMovement(Vec3.ZERO);
            return;
        }
        double speed = Math.min(ThrownIgnidracoEntity.PULL_SPEED, Math.max(0.3, distance - 1.0));
        me.setDeltaMovement(delta.scale(speed / distance));
        me.resetFallDistance();
    }

    @Nullable
    private static ThrownIgnidracoEntity pullingSpear(LocalPlayer me) {
        List<ThrownIgnidracoEntity> spears = me.level().getEntitiesOfClass(ThrownIgnidracoEntity.class,
                me.getBoundingBox().inflate(ThrownIgnidracoEntity.PULL_MAX_DISTANCE + 8.0),
                spear -> spear.isPulling() && spear.getOwner() == me);
        return spears.isEmpty() ? null : spears.getFirst();
    }
}
