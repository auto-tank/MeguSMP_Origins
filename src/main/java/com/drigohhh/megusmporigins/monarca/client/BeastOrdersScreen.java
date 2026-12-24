package com.drigohhh.megusmporigins.monarca.client;

import com.drigohhh.megusmporigins.monarca.BeastOrders;
import com.drigohhh.megusmporigins.network.BeastCommandPayload;
import com.drigohhh.megusmporigins.network.BeastMenuPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

// Menu do Comando das Bestas (skill 3 do Monarca Espectral), no mesmo formato do menu do Pacto com Familiar
// (FamiliarScreen): uma ordem por botão, também pelas teclas 1 a 5, valendo para todas as bestas em campo. Não pausa o
// jogo. Cada ordem vai para o servidor (BeastCommandPayload) e fecha o menu.
public class BeastOrdersScreen extends Screen {
    private static final int BUTTON_WIDTH = 220;
    private static final int BUTTON_HEIGHT = 20;
    private static final int GAP = 4;
    private static final int TEXT_COLOR = 0xFFFFFF;
    private static final int INFO_COLOR = 0x7DD3FC;

    private final BeastMenuPayload state;
    private final Button[] orders = new Button[5];

    private BeastOrdersScreen(BeastMenuPayload state) {
        super(Component.literal("Comando das Bestas"));
        this.state = state;
    }

    public static void open(BeastMenuPayload state) {
        Minecraft.getInstance().setScreen(new BeastOrdersScreen(state));
    }

    @Override
    protected void init() {
        boolean any = state.beasts() > 0;
        BeastOrders.Stance stance = BeastOrders.Stance.byId(state.stance());
        boolean guarding = state.has(BeastMenuPayload.FLAG_GUARDING);
        boolean hasTarget = state.has(BeastMenuPayload.FLAG_TARGET);

        int x = (this.width - BUTTON_WIDTH) / 2;
        int y = this.height / 2 - 40;
        Component attack = !hasTarget ? Component.literal("1. Atacar (mire em alguém antes de abrir)")
                : state.has(BeastMenuPayload.FLAG_ALLY) ? Component.literal("1. Proteger: ").append(state.target())
                : Component.literal("1. Atacar: ").append(state.target());
        orders[0] = add(attack, BeastOrders.ORDER_ATTACK, x, y, any && hasTarget);
        orders[1] = add(mark(Component.literal("2. Proteger você (seguir e lutar)"), any && stance == BeastOrders.Stance.PROTECT && !guarding),
                BeastOrders.ORDER_PROTECT, x, y + (BUTTON_HEIGHT + GAP), any);
        orders[2] = add(mark(Component.literal("3. Atacar mobs ao redor"), any && stance == BeastOrders.Stance.MOBS),
                BeastOrders.ORDER_HUNT_MOBS, x, y + 2 * (BUTTON_HEIGHT + GAP), any);
        orders[3] = add(mark(Component.literal("4. Atacar players ao redor"), any && stance == BeastOrders.Stance.PLAYERS),
                BeastOrders.ORDER_HUNT_PLAYERS, x, y + 3 * (BUTTON_HEIGHT + GAP), any);
        orders[4] = add(mark(Component.literal("5. Atacar todos ao redor"), any && stance == BeastOrders.Stance.ALL),
                BeastOrders.ORDER_HUNT_ALL, x, y + 4 * (BUTTON_HEIGHT + GAP), any);
        this.addRenderableWidget(Button.builder(Component.literal("Fechar"), button -> this.onClose())
                .bounds(x, y + 5 * (BUTTON_HEIGHT + GAP) + GAP, BUTTON_WIDTH, BUTTON_HEIGHT).build());
    }

    private static Component mark(MutableComponent label, boolean current) {
        return current ? label.append(Component.literal("  ✔").withStyle(ChatFormatting.GREEN)) : label;
    }

    private Button add(Component label, byte order, int x, int y, boolean active) {
        Button button = Button.builder(label, b -> send(order)).bounds(x, y, BUTTON_WIDTH, BUTTON_HEIGHT).build();
        button.active = active;
        return this.addRenderableWidget(button);
    }

    private void send(byte order) {
        PacketDistributor.sendToServer(new BeastCommandPayload(order));
        this.onClose();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        int index = keyCode - GLFW.GLFW_KEY_1;
        if (index >= 0 && index < orders.length && orders[index] != null && orders[index].active) {
            orders[index].onPress();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int top = this.height / 2 - 40;
        graphics.drawCenteredString(this.font, this.title, this.width / 2, top - 34, TEXT_COLOR);
        graphics.drawCenteredString(this.font, status(), this.width / 2, top - 18, INFO_COLOR);
    }

    private Component status() {
        if (state.beasts() <= 0) {
            return Component.literal("Nenhuma besta sua está em campo.");
        }
        MutableComponent text = Component.literal(state.beasts() == 1 ? "1 besta em campo" : state.beasts() + " bestas em campo");
        if (state.has(BeastMenuPayload.FLAG_GUARDING)) {
            return text.append(" · Protegendo ").append(state.guarded());
        }
        return text.append(switch (BeastOrders.Stance.byId(state.stance())) {
            case PROTECT -> " · Protegendo você";
            case MOBS -> " · Atacando mobs";
            case PLAYERS -> " · Atacando players";
            case ALL -> " · Atacando todos";
        });
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
