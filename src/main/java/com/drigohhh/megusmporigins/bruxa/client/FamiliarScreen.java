package com.drigohhh.megusmporigins.bruxa.client;

import com.drigohhh.megusmporigins.bruxa.Familiar;
import com.drigohhh.megusmporigins.network.FamiliarCommandPayload;
import com.drigohhh.megusmporigins.network.FamiliarMenuPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

// Menu do Pacto com Familiar (skill 2 da Bruxa Coração): uma ordem por botão, também pelas teclas 1 a 5. Não pausa o
// jogo. Cada ordem vai para o servidor (FamiliarCommandPayload) e fecha o menu.
public class FamiliarScreen extends Screen {
    private static final int BUTTON_WIDTH = 200;
    private static final int BUTTON_HEIGHT = 20;
    private static final int GAP = 4;
    private static final int TEXT_COLOR = 0xFFFFFF;
    private static final int INFO_COLOR = 0xD8B4FE;

    private final FamiliarMenuPayload state;
    private final Button[] orders = new Button[5];

    private FamiliarScreen(FamiliarMenuPayload state) {
        super(Component.literal("Pacto com Familiar"));
        this.state = state;
    }

    public static void open(FamiliarMenuPayload state) {
        Minecraft.getInstance().setScreen(new FamiliarScreen(state));
    }

    @Override
    protected void init() {
        boolean nearby = state.status() == FamiliarMenuPayload.STATUS_NEARBY;
        boolean passive = state.has(FamiliarMenuPayload.FLAG_PASSIVE);
        boolean sitting = state.has(FamiliarMenuPayload.FLAG_SITTING);
        boolean hasTarget = state.has(FamiliarMenuPayload.FLAG_TARGET);

        int x = (this.width - BUTTON_WIDTH) / 2;
        int y = this.height / 2 - 40;
        Component attack = !hasTarget ? Component.literal("1. Atacar (mire em alguém antes de abrir)")
                : state.has(FamiliarMenuPayload.FLAG_ALLY) ? Component.literal("1. Proteger: ").append(state.target())
                : Component.literal("1. Atacar: ").append(state.target());
        orders[0] = add(attack, Familiar.ORDER_ATTACK, x, y, nearby && hasTarget);
        orders[1] = add(mark(Component.literal("2. Proteger (seguir e lutar)"), nearby && !passive),
                Familiar.ORDER_PROTECT, x, y + (BUTTON_HEIGHT + GAP), nearby);
        orders[2] = add(mark(Component.literal("3. Passivo (só seguir)"), nearby && passive),
                Familiar.ORDER_PASSIVE, x, y + 2 * (BUTTON_HEIGHT + GAP), nearby);
        orders[3] = add(Component.literal(sitting ? "4. Levantar" : "4. Sentar"),
                Familiar.ORDER_SIT, x, y + 3 * (BUTTON_HEIGHT + GAP), nearby);
        orders[4] = add(Component.literal("5. Chamar para perto"),
                Familiar.ORDER_CALL, x, y + 4 * (BUTTON_HEIGHT + GAP), nearby);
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
        PacketDistributor.sendToServer(new FamiliarCommandPayload(order));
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
        Component name = state.catName();
        return switch (state.status()) {
            case FamiliarMenuPayload.STATUS_NEARBY -> name.copy().append(" · ")
                    .append(state.has(FamiliarMenuPayload.FLAG_PASSIVE) ? "Passivo" : "Protegendo")
                    .append(state.has(FamiliarMenuPayload.FLAG_SITTING) ? " · Sentado" : "");
            case FamiliarMenuPayload.STATUS_DEAD -> name.copy().append(" está voltando do além... ("
                    + state.respawnSeconds() + "s)");
            case FamiliarMenuPayload.STATUS_FAR -> name.copy().append(" está longe demais para ouvir você.");
            default -> Component.literal("Você ainda não tem um familiar: domestique um gato para selar o pacto.");
        };
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
