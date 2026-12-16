package com.drigohhh.megusmporigins.pinoquio.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.pinoquio.ClockworkBody;
import com.drigohhh.megusmporigins.registry.pinoquio.PinoquioRegistry;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.WeakHashMap;

// Posso me mexer! Posso falar!, lado do cliente (o estado vem do atributo megusmp_origins:clockwork_state):
// - petrificado: andar, pular, agachar, atacar, usar, abrir o inventário, largar e trocar de mão não fazem nada, o
//   mouse não gira a câmera e a pose fica a do momento em que ele parou (o cliente decide a própria pose a cada tick).
//   Depois do minuto o espaço passa: é o pulinho que o servidor percebe para ele virar o coração. O preto e branco é
//   ligado por OutOfDraftView (o mesmo shader do Fora do Rascunho). Um relógio toca em loop no corpo parado;
// - os corações do HUD aparecem vazios enquanto ele está petrificado;
// - na forma de coração ele fica sempre de pé, com a hitbox de 1 bloco recalculada em todos os clientes. Ele tem um
//   espaço de inventário só (o primeiro da barra, ver ClockworkRules): a barra mostra só esse espaço, ele fica sempre
//   selecionado (teclas de número e rodinha não trocam) e o inventário e a troca de mão não abrem; baús abrem normal;
// - ao voltar ao normal sem ter morrido, o Órgão P aparece na tela como o totem aparece ao ser usado.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class ClockworkBodyClient {
    private static final ResourceLocation EMPTY_HEARTS = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "clockwork_empty_hearts");
    private static final ResourceLocation HEART_CONTAINER = ResourceLocation.withDefaultNamespace("hud/heart/container");
    private static final ResourceLocation HEART_CONTAINER_HARDCORE = ResourceLocation.withDefaultNamespace("hud/heart/container_hardcore");
    // Sem fome, a saturação que o AppleSkin desenha sobre a barra de fome (escondida pelo NeoOrigins) também some: a
    // saturação travada que dá a regeneração (ClockworkRules) não aparece
    private static final ResourceLocation APPLESKIN_SATURATION = ResourceLocation.fromNamespaceAndPath("appleskin", "saturation_level");
    // Com essa sensibilidade a conta vanilla (sensibilidade × 0,6 + 0,2) dá zero: o mouse não gira a câmera
    private static final double FROZEN_SENSITIVITY = -(double) 0.2F / (double) 0.6F;
    // A barra de um espaço da forma de coração, feita com os sprites da barra vanilla (182x22, espaços de 20 px)
    private static final ResourceLocation HEART_HOTBAR = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "clockwork_heart_hotbar");
    private static final ResourceLocation HOTBAR_SPRITE = ResourceLocation.withDefaultNamespace("hud/hotbar");
    private static final ResourceLocation HOTBAR_SELECTION_SPRITE = ResourceLocation.withDefaultNamespace("hud/hotbar_selection");
    private static final int HOTBAR_WIDTH = 182;
    private static final int HOTBAR_HEIGHT = 22;
    private static final int SLOT_WIDTH = 22;
    private static final int HEART_SLOT = 0;
    // Mesmo tamanho, espaçamento e fileiras dos corações vanilla
    private static final int HEART_SIZE = 9;
    private static final int HEART_SPACING = 8;
    private static final int HEARTS_PER_ROW = 10;

    @Nullable
    private static LocalPlayer lastPlayer;
    private static int lastState;
    private static boolean poseForced;
    // Se cada jogador que este cliente enxerga estava em forma de coração no último tick: a hitbox muda junto
    private static final Map<Player, Boolean> HEART_SIZED = new WeakHashMap<>();
    // O relógio de cada corpo petrificado à vista, até ele voltar ao normal ou virar o coração
    private static final float CLOCK_VOLUME = 1.0f;
    private static final Map<Player, PlayerLoopSound> CLOCKS = new WeakHashMap<>();

    private ClockworkBodyClient() {}

    // Antes do vanilla ler as teclas neste tick
    @SubscribeEvent
    public static void onClientTickPre(ClientTickEvent.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null || ClockworkBody.state(me) == ClockworkBody.NORMAL) {
            return;
        }
        consume(minecraft.options.keyInventory);
        consume(minecraft.options.keySwapOffhand);
        if (ClockworkBody.isPetrified(me)) {
            consume(minecraft.options.keyDrop);
        } else {
            for (KeyMapping hotbarKey : minecraft.options.keyHotbarSlots) {
                consume(hotbarKey);
            }
        }
    }

    // Na forma de coração a rodinha não troca de espaço na barra
    @SubscribeEvent
    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me != null && ClockworkBody.isHeartForm(me) && Minecraft.getInstance().screen == null) {
            event.setCanceled(true);
        }
    }

    private static void consume(KeyMapping key) {
        while (key.consumeClick()) {
            // só esvazia os cliques acumulados
        }
    }

    @SubscribeEvent
    public static void onClockTick(ClientTickEvent.Post event) {
        PlayerLoopSound.update(CLOCKS, PinoquioRegistry.PETRIFIED_CLOCK.get(), ClockworkBody::isPetrified, CLOCK_VOLUME);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        // A hitbox e os olhos de 1 bloco (ClockworkRules.onSize) só são recalculados quando alguém pede: aqui, ao
        // entrar ou sair da forma de coração, para todos os jogadores à vista (no servidor quem pede é ClockworkBody)
        if (minecraft.level != null) {
            for (AbstractClientPlayer player : minecraft.level.players()) {
                boolean heart = ClockworkBody.isHeartForm(player);
                Boolean before = HEART_SIZED.put(player, heart);
                if (before == null ? heart : before != heart) {
                    player.refreshDimensions();
                }
            }
        }

        LocalPlayer me = minecraft.player;
        if (me == null) {
            lastPlayer = null;
            lastState = ClockworkBody.NORMAL;
            poseForced = false;
            return;
        }
        int state = ClockworkBody.state(me);
        // Voltou ao normal sem morrer (o Órgão P devolvido ou a volta ao corpo): o Órgão P aparece como o totem
        if (me == lastPlayer && lastState != ClockworkBody.NORMAL && state == ClockworkBody.NORMAL && me.isAlive()) {
            Minecraft.getInstance().gameRenderer.displayItemActivation(new ItemStack(PinoquioRegistry.CLOCKWORK_HEART.get()));
        }
        lastPlayer = me;
        lastState = state;

        // O cliente decide a própria pose a cada tick: petrificado, a do momento em que parou; coração, de pé ou
        // agachado com o shift (o servidor faz o mesmo em ClockworkRules)
        if (ClockworkBody.isPetrified(me)) {
            if (!poseForced) {
                me.setForcedPose(ClockworkBody.frozenPose(me.getPose()));
                poseForced = true;
            }
        } else if (ClockworkBody.isHeartForm(me)) {
            Pose pose = me.isShiftKeyDown() ? Pose.CROUCHING : Pose.STANDING;
            if (me.getForcedPose() != pose) {
                me.setForcedPose(pose);
            }
            poseForced = true;
            // O espaço do coração sempre na mão (o servidor faz o mesmo)
            me.getInventory().selected = HEART_SLOT;
        } else if (poseForced) {
            me.setForcedPose(null);
            poseForced = false;
        }
    }

    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        int state = ClockworkBody.state(event.getEntity());
        if (state != ClockworkBody.PETRIFIED && state != ClockworkBody.CAN_BECOME_HEART) {
            return;
        }
        Input input = event.getInput();
        input.forwardImpulse = 0;
        input.leftImpulse = 0;
        input.up = false;
        input.down = false;
        input.left = false;
        input.right = false;
        input.shiftKeyDown = false;
        if (state == ClockworkBody.PETRIFIED) {
            input.jumping = false;
        }
    }

    @SubscribeEvent
    public static void onTurn(CalculatePlayerTurnEvent event) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me != null && ClockworkBody.isPetrified(me)) {
            event.setMouseSensitivity(FROZEN_SENSITIVITY);
            event.setCinematicCameraEnabled(false);
        }
    }

    // Petrificado não ataca, não usa nada e não escolhe bloco; o coração não escolhe bloco (trocaria o espaço da barra)
    @SubscribeEvent
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me != null && (ClockworkBody.isPetrified(me) || (ClockworkBody.isHeartForm(me) && event.isPickBlock()))) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    // Petrificado nenhuma tela de container abre; o coração abre baús, mas não o próprio inventário
    @SubscribeEvent
    public static void onScreenOpening(ScreenEvent.Opening event) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me == null) {
            return;
        }
        Screen screen = event.getNewScreen();
        if ((ClockworkBody.isPetrified(me) && screen instanceof AbstractContainerScreen<?>)
                || (ClockworkBody.isHeartForm(me) && (screen instanceof InventoryScreen || screen instanceof CreativeModeInventoryScreen))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.PLAYER_HEALTH, EMPTY_HEARTS, ClockworkBodyClient::renderEmptyHearts);
        event.registerAbove(VanillaGuiLayers.HOTBAR, HEART_HOTBAR, ClockworkBodyClient::renderHeartSlot);
    }

    @SubscribeEvent
    public static void onRenderLayer(RenderGuiLayerEvent.Pre event) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me == null || !ClockworkBody.isClockwork(me)) {
            return;
        }
        ResourceLocation name = event.getName();
        if (name.equals(APPLESKIN_SATURATION)
                || (name.equals(VanillaGuiLayers.PLAYER_HEALTH) && ClockworkBody.isPetrified(me))
                || (name.equals(VanillaGuiLayers.HOTBAR) && ClockworkBody.isHeartForm(me))) {
            event.setCanceled(true);
        }
    }

    // A barra do coração: só o primeiro espaço da barra vanilla, centralizado, com a moldura de selecionado e o item
    private static void renderHeartSlot(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null || !ClockworkBody.isHeartForm(me) || minecraft.options.hideGui || me.isSpectator()) {
            return;
        }
        int x = graphics.guiWidth() / 2 - SLOT_WIDTH / 2;
        int y = graphics.guiHeight() - HOTBAR_HEIGHT;
        RenderSystem.enableBlend();
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, -90.0F);
        // O começo da barra vanilla (borda esquerda e o primeiro espaço) e a borda direita dela
        graphics.blitSprite(HOTBAR_SPRITE, HOTBAR_WIDTH, HOTBAR_HEIGHT, 0, 0, x, y, SLOT_WIDTH - 1, HOTBAR_HEIGHT);
        graphics.blitSprite(HOTBAR_SPRITE, HOTBAR_WIDTH, HOTBAR_HEIGHT, HOTBAR_WIDTH - 1, 0, x + SLOT_WIDTH - 1, y, 1, HOTBAR_HEIGHT);
        graphics.blitSprite(HOTBAR_SELECTION_SPRITE, x - 1, y - 1, 24, 23);
        graphics.pose().popPose();
        RenderSystem.disableBlend();

        ItemStack held = me.getInventory().getItem(HEART_SLOT);
        if (!held.isEmpty()) {
            graphics.renderItem(held, x + 3, y + 3);
            graphics.renderItemDecorations(minecraft.font, held, x + 3, y + 3);
        }
    }

    // Os contêineres vazios dos corações, no mesmo lugar e nas mesmas fileiras dos corações vanilla
    private static void renderEmptyHearts(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null || !ClockworkBody.isPetrified(me) || minecraft.options.hideGui || minecraft.gameMode == null
                || !minecraft.gameMode.canHurtPlayer()) {
            return;
        }
        float maxHealth = (float) me.getAttributeValue(Attributes.MAX_HEALTH);
        int hearts = Mth.ceil(maxHealth / 2.0f);
        int rows = Mth.ceil(maxHealth / 2.0f / HEARTS_PER_ROW);
        int rowHeight = Math.max(10 - (rows - 2), 3);
        int left = graphics.guiWidth() / 2 - 91;
        int top = graphics.guiHeight() - minecraft.gui.leftHeight;
        ResourceLocation sprite = me.level().getLevelData().isHardcore() ? HEART_CONTAINER_HARDCORE : HEART_CONTAINER;
        RenderSystem.enableBlend();
        for (int i = hearts - 1; i >= 0; i--) {
            graphics.blitSprite(sprite, left + (i % HEARTS_PER_ROW) * HEART_SPACING, top - (i / HEARTS_PER_ROW) * rowHeight,
                    HEART_SIZE, HEART_SIZE);
        }
        RenderSystem.disableBlend();
        // Empurra para cima o que vem depois (armadura etc.), como os corações vanilla fazem
        minecraft.gui.leftHeight += (rows - 1) * rowHeight + 10;
    }
}
