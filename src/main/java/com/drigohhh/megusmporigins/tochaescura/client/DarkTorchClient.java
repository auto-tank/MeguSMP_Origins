package com.drigohhh.megusmporigins.tochaescura.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.client.TintedPlayerRender;
import com.drigohhh.megusmporigins.registry.tochaescura.TochaEscuraRegistry;
import com.drigohhh.megusmporigins.tochaescura.DarkTorch;
import com.drigohhh.megusmporigins.tochaescura.ShadowCommand;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.util.TriState;

import javax.annotation.Nullable;
import java.util.List;

// A Tocha Escura e sua Fome, lado do cliente (o estado vem dos atributos sincronizados, ver DarkTorch e ShadowCommand):
// - quem está com a tocha vê um espaço travado do lado direito da hotbar (o mesmo desenho do espaço das armas, que fica
//   do lado esquerdo) e na tela do inventário (à esquerda, abaixo do das armas), com a Tocha Escura acesa ou a Marca
//   (apagada) e, passando o mouse, o que aconteceu com ele. É travado e só existe enquanto ele tiver a tocha;
// - a sombra do pacto é desenhada preta e translúcida (TintedPlayerRender), soltando fumaça;
// - quem está escondido na sombra do marcado não é desenhado para ninguém (nem o nome), e não vê a própria mão.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class DarkTorchClient {
    private static final ResourceLocation HUD_LAYER = MeguSMPOrigins.id("dark_torch_slot");
    private static final ResourceLocation OFFHAND_RIGHT = ResourceLocation.withDefaultNamespace("hud/hotbar_offhand_right");
    private static final int SLOT_WIDTH = 29;
    private static final int ATTACK_INDICATOR_SHIFT = 26;
    // No inventário, do lado de fora da borda esquerda, logo abaixo do espaço das armas (na direita ficam os efeitos)
    private static final int INV_SLOT_X = -23;
    private static final int INV_SLOT_Y = 88;
    // A sombra: quase preta e translúcida
    private static final float SHADOW_RGB = 0.06f;
    private static final float SHADOW_ALPHA = 0.6f;
    private static final float SMOKE_CHANCE = 0.25f;

    private DarkTorchClient() {}

    @Nullable
    private static ItemStack torch(@Nullable LocalPlayer me) {
        if (me == null || me.isSpectator()) {
            return null;
        }
        return switch (DarkTorch.state(me)) {
            case DarkTorch.LIT -> new ItemStack(TochaEscuraRegistry.TOCHA_ESCURA.get());
            case DarkTorch.MARKED -> new ItemStack(TochaEscuraRegistry.MARCA_DA_TOCHA_ESCURA.get());
            default -> null;
        };
    }

    // ===== O espaço ao lado da hotbar =====

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR, HUD_LAYER, DarkTorchClient::renderHud);
    }

    private static void renderHud(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        ItemStack torch = torch(me);
        if (minecraft.options.hideGui || torch == null || minecraft.level == null) {
            return;
        }
        // Depois da mão secundária (quando ela fica à direita) ou do indicador de ataque da hotbar
        int x = graphics.guiWidth() / 2 + 91;
        if (me.getMainArm() == HumanoidArm.LEFT) {
            if (!me.getOffhandItem().isEmpty()) {
                x += SLOT_WIDTH;
            }
        } else if (minecraft.options.attackIndicator().get() == AttackIndicatorStatus.HOTBAR) {
            x += ATTACK_INDICATOR_SHIFT;
        }
        RenderSystem.enableBlend();
        graphics.blitSprite(OFFHAND_RIGHT, x, graphics.guiHeight() - 23, SLOT_WIDTH, 24);
        RenderSystem.disableBlend();
        graphics.renderItem(torch, x + 10, graphics.guiHeight() - 19);
    }

    // ===== O espaço na tela do inventário =====

    @SubscribeEvent
    public static void onScreenRender(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof InventoryScreen screen) || screen.getRecipeBookComponent().isVisible()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        ItemStack torch = torch(me);
        if (torch == null) {
            return;
        }
        GuiGraphics graphics = event.getGuiGraphics();
        int x = slotX(screen);
        int y = slotY(screen);
        graphics.fill(x - 4, y - 4, x + 20, y + 20, 0xFF000000);
        graphics.fill(x - 3, y - 3, x + 19, y + 19, 0xFFC6C6C6);
        graphics.fill(x - 3, y - 3, x + 18, y - 2, 0xFFFFFFFF);
        graphics.fill(x - 3, y - 3, x - 2, y + 18, 0xFFFFFFFF);
        graphics.fill(x - 2, y + 18, x + 19, y + 19, 0xFF555555);
        graphics.fill(x + 18, y - 2, x + 19, y + 19, 0xFF555555);
        graphics.fill(x - 1, y - 1, x + 17, y + 17, 0xFF373737);
        graphics.fill(x, y, x + 17, y + 17, 0xFFFFFFFF);
        graphics.fill(x, y, x + 16, y + 16, 0xFF8B8B8B);
        graphics.renderItem(torch, x, y);
        int mouseX = event.getMouseX();
        int mouseY = event.getMouseY();
        if (isOverSlot(screen, mouseX, mouseY) && screen.getMenu().getCarried().isEmpty()) {
            graphics.renderComponentTooltip(minecraft.font, describe(torch, DarkTorch.state(me) == DarkTorch.LIT),
                    mouseX, mouseY);
        }
    }

    // O que aconteceu com ele, ao passar o mouse
    private static List<Component> describe(ItemStack torch, boolean lit) {
        if (lit) {
            return List.of(torch.getHoverName(),
                    Component.literal("Você está sob o teste da Tocha Escura.").withStyle(ChatFormatting.GOLD),
                    Component.literal("Levar dano, encostar na água, ficar na chuva,").withStyle(ChatFormatting.GRAY),
                    Component.literal("ficar no frio ou atacar quem a acendeu a apaga.").withStyle(ChatFormatting.GRAY),
                    Component.literal("A tocha não pode ser tirada deste espaço.").withStyle(ChatFormatting.DARK_GRAY));
        }
        return List.of(torch.getHoverName(),
                Component.literal("Você foi marcado: a sua Tocha Escura se apagou.").withStyle(ChatFormatting.DARK_PURPLE),
                Component.literal("Quem a acendeu pode prender o corpo e a fome").withStyle(ChatFormatting.GRAY),
                Component.literal("dele a você, ou se esconder na sua sombra.").withStyle(ChatFormatting.GRAY),
                Component.literal("A Marca some em 10 minutos e não pode").withStyle(ChatFormatting.DARK_GRAY),
                Component.literal("ser tirada deste espaço.").withStyle(ChatFormatting.DARK_GRAY));
    }

    // O espaço é travado: o clique nele não faz nada (fora da janela, o vanilla jogaria no chão o item do cursor)
    @SubscribeEvent
    public static void onMouseClick(ScreenEvent.MouseButtonPressed.Pre event) {
        if (event.getScreen() instanceof InventoryScreen screen && !screen.getRecipeBookComponent().isVisible()
                && torch(Minecraft.getInstance().player) != null
                && isOverSlot(screen, event.getMouseX(), event.getMouseY())) {
            event.setCanceled(true);
        }
    }

    private static int slotX(InventoryScreen screen) {
        return screen.getGuiLeft() + INV_SLOT_X;
    }

    private static int slotY(InventoryScreen screen) {
        return screen.getGuiTop() + INV_SLOT_Y;
    }

    private static boolean isOverSlot(InventoryScreen screen, double mouseX, double mouseY) {
        int x = slotX(screen);
        int y = slotY(screen);
        return mouseX >= x - 1 && mouseX < x + 17 && mouseY >= y - 1 && mouseY < y + 17;
    }

    // ===== A sombra =====

    // HIGH: quem está escondido some antes de qualquer outro desenho
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onHidePlayer(RenderPlayerEvent.Pre event) {
        if (ShadowCommand.isHidden(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    // LOWEST: se outro poder já escondeu o jogador, ele continua escondido
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderShadow(RenderPlayerEvent.Pre event) {
        if (!TintedPlayerRender.isRedrawing() && ShadowCommand.shadowState(event.getEntity()) == ShadowCommand.PACT) {
            TintedPlayerRender.redraw(event, SHADOW_RGB, SHADOW_ALPHA);
        }
    }

    @SubscribeEvent
    public static void onNameTag(RenderNameTagEvent event) {
        if (event.getEntity() instanceof Player player && ShadowCommand.isHidden(player)) {
            event.setCanRender(TriState.FALSE);
        }
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me != null && ShadowCommand.isHidden(me)) {
            event.setCanceled(true);
        }
    }

    // A sombra do pacto solta fumaça
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.isPaused()) {
            return;
        }
        for (AbstractClientPlayer player : level.players()) {
            if (ShadowCommand.shadowState(player) != ShadowCommand.PACT) {
                continue;
            }
            RandomSource random = player.getRandom();
            if (random.nextFloat() < SMOKE_CHANCE) {
                level.addParticle(ParticleTypes.SMOKE,
                        player.getX() + (random.nextDouble() - 0.5) * player.getBbWidth(),
                        player.getY() + random.nextDouble() * player.getBbHeight(),
                        player.getZ() + (random.nextDouble() - 0.5) * player.getBbWidth(), 0.0, 0.02, 0.0);
            }
        }
    }
}
