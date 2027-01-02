package com.drigohhh.megusmporigins.minhoca.client;

import com.drigohhh.megusmporigins.client.HudBars;
import com.drigohhh.megusmporigins.minhoca.Adapt;
import com.drigohhh.megusmporigins.minhoca.CosmicWorm;
import com.drigohhh.megusmporigins.minhoca.DesertTouch;
import com.drigohhh.megusmporigins.minhoca.WormForm;
import com.drigohhh.megusmporigins.minhoca.WormStage;
import com.drigohhh.megusmporigins.network.WormChoicePayload;
import com.drigohhh.megusmporigins.network.WormWheelPayload;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

// A roda do Adaptar... (aberta pelo WormWheelPayload): uma fatia por forma, com o ícone e o nome. Clicar na fatia (ou
// apertar o número dela) pede a troca ao servidor e fecha; Esc fecha sem trocar.
// - A forma atual tem a borda na cor dela; a que não pode agora fica apagada, e o motivo aparece embaixo ao passar o mouse.
// - No meio: quanto falta da recarga ou, podendo trocar, quanto a forma em que está o mouse vai causar.
// - Na Deserta do nível 25, os dois botões do toque (DesertTouch) ficam embaixo da roda.
// O fundo não escurece nem borra: dá para abrir a roda no meio de uma luta sem perder o mundo de vista.
public class WormWheelScreen extends Screen {
    private static final int FORMS = WormForm.values().length;
    private static final float SLICE = Mth.TWO_PI / FORMS;
    private static final float GAP = 0.025f;
    private static final int ARC_STEPS = 14;
    private static final int ICON = 32;
    private static final int PANEL = 0xC8120C1C;
    private static final int PANEL_REFUSED = 0xA0101010;
    private static final int TEXT = 0xFFE8E2F2;
    private static final int TEXT_DIM = 0xFF8C8796;
    private static final int TEXT_BAD = 0xFFFF6B6B;

    private final WormWheelPayload state;
    // gameTime em que a recarga acaba
    private final long readyAt;
    private int centerX;
    private int centerY;
    private int outer;
    private int inner;

    private WormWheelScreen(WormWheelPayload state, long now) {
        super(Component.translatable("screen.megusmp_origins.worm_wheel.title"));
        this.state = state;
        this.readyAt = now + state.cooldownTicks();
    }

    public static void open(WormWheelPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null && payload.refusals().size() == FORMS && payload.cooldowns().size() == FORMS) {
            minecraft.setScreen(new WormWheelScreen(payload, minecraft.level.getGameTime()));
        }
    }

    @Override
    protected void init() {
        this.outer = Mth.clamp((this.height - 96) / 2, 60, 92);
        this.inner = this.outer * 3 / 8;
        this.centerX = this.width / 2;
        this.centerY = this.height / 2 - 6;
        if (this.state.touch() >= 0) {
            addTouch(DesertTouch.FORTUNE, "fortune", this.centerX - 104);
            addTouch(DesertTouch.SILK_TOUCH, "silk", this.centerX + 4);
        }
    }

    private void addTouch(int touch, String key, int x) {
        boolean current = this.state.touch() == touch;
        LocalPlayer me = Minecraft.getInstance().player;
        boolean free = this.state.touch() == DesertTouch.NONE || me != null && WormStage.of(me) >= WormStage.MAX;
        Component name = Component.translatable("screen.megusmp_origins.worm_wheel." + key);
        Button button = Button.builder(current ? Component.literal("✔ ").append(name) : name, pressed -> {
            PacketDistributor.sendToServer(new WormChoicePayload(true, (byte) touch));
            onClose();
        }).bounds(x, this.centerY + this.outer + 30, 100, 20).tooltip(Tooltip.create(current
                ? Component.translatable("screen.megusmp_origins.worm_wheel.touch_current")
                : free ? Component.translatable("screen.megusmp_origins.worm_wheel.touch_free")
                : Component.translatable("screen.megusmp_origins.worm_wheel.touch_cost", DesertTouch.LEVEL_COST,
                DesertTouch.LAPIS_COST))).build();
        button.active = !current;
        addRenderableWidget(button);
    }

    // A forma embaixo do mouse; -1 = nenhuma
    private int hovered(double mouseX, double mouseY) {
        double dx = mouseX - this.centerX;
        double dy = mouseY - this.centerY;
        double distance = Math.sqrt(dx * dx + dy * dy);
        if (distance < this.inner || distance > this.outer + 6) {
            return -1;
        }
        // 0 = para cima, no sentido do relógio; a primeira fatia fica centrada em cima
        double angle = Math.atan2(dx, -dy) + SLICE / 2;
        return Math.floorMod((int) Math.floor(angle / SLICE), FORMS);
    }

    private Adapt.Refusal refusal(int index) {
        return Adapt.Refusal.byIndex(this.state.refusals().get(index));
    }

    private int secondsLeft() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level == null ? 0 : (int) Math.max(0L, (this.readyAt - minecraft.level.getGameTime() + 19) / 20);
    }

    private void choose(int index) {
        // O servidor confere de novo e avisa o que for preciso
        PacketDistributor.sendToServer(new WormChoicePayload(false, (byte) index));
        onClose();
    }

    private boolean canChoose(int index) {
        return refusal(index) == Adapt.Refusal.NONE && secondsLeft() == 0;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int index = hovered(mouseX, mouseY);
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && index >= 0 && canChoose(index)) {
            choose(index);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        int index = keyCode - GLFW.GLFW_KEY_1;
        if (index >= 0 && index < FORMS && canChoose(index)) {
            choose(index);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void tick() {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me == null || !me.isAlive() || !CosmicWorm.isWorm(me)) {
            onClose();
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int seconds = secondsLeft();
        int over = hovered(mouseX, mouseY);
        for (int i = 0; i < FORMS; i++) {
            drawSlice(graphics, i, i == over, seconds > 0);
        }
        graphics.flush();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int seconds = secondsLeft();
        int over = hovered(mouseX, mouseY);
        int iconRadius = (this.inner + this.outer) / 2;
        for (int i = 0; i < FORMS; i++) {
            WormForm form = WormForm.byIndex(i);
            Adapt.Refusal refusal = refusal(i);
            boolean dim = refusal != Adapt.Refusal.NONE && refusal != Adapt.Refusal.CURRENT || seconds > 0
                    && refusal != Adapt.Refusal.CURRENT;
            int x = this.centerX + Math.round(Mth.sin(i * SLICE) * iconRadius);
            int y = this.centerY - Math.round(Mth.cos(i * SLICE) * iconRadius) - 5;
            RenderSystem.enableBlend();
            graphics.setColor(1.0f, 1.0f, 1.0f, dim ? 0.4f : 1.0f);
            graphics.blit(form.icon(), x - ICON / 2, y - ICON / 2, 0, 0, ICON, ICON, ICON, ICON);
            graphics.setColor(1.0f, 1.0f, 1.0f, 1.0f);
            graphics.drawCenteredString(this.font, form.displayName(), x, y + ICON / 2 + 1,
                    dim ? TEXT_DIM : 0xFF000000 | form.color);
        }
        graphics.drawCenteredString(this.font, this.title, this.centerX, this.centerY - this.outer - 16, TEXT);
        drawCenter(graphics, over, seconds);
        if (over >= 0) {
            drawHint(graphics, over, seconds);
        }
    }

    private void drawCenter(GuiGraphics graphics, int over, int seconds) {
        if (seconds > 0) {
            graphics.drawCenteredString(this.font, Component.translatable("screen.megusmp_origins.worm_wheel.wait"),
                    this.centerX, this.centerY - 10, TEXT_DIM);
            graphics.drawCenteredString(this.font, time(seconds), this.centerX, this.centerY + 1, TEXT_BAD);
        } else if (over >= 0 && refusal(over) == Adapt.Refusal.NONE) {
            graphics.drawCenteredString(this.font, Component.translatable("screen.megusmp_origins.worm_wheel.cooldown"),
                    this.centerX, this.centerY - 10, TEXT_DIM);
            graphics.drawCenteredString(this.font, time(this.state.cooldowns().get(over)), this.centerX, this.centerY + 1, TEXT);
        }
    }

    // Embaixo da roda: o que a forma faz e, se ela não pode agora, o motivo
    private void drawHint(GuiGraphics graphics, int over, int seconds) {
        WormForm form = WormForm.byIndex(over);
        int y = this.centerY + this.outer + 7;
        line(graphics, Component.translatable("worm_form.megusmp_origins." + form.id + ".hint"), y, TEXT);
        Adapt.Refusal refusal = refusal(over);
        if (refusal != Adapt.Refusal.NONE) {
            line(graphics, refusal.text(form), y + 11, refusal == Adapt.Refusal.CURRENT ? TEXT_DIM : TEXT_BAD);
        }
    }

    // Com um fundo escuro: atrás da roda está o mundo, que pode ser neve ou céu
    private void line(GuiGraphics graphics, Component text, int y, int color) {
        int half = this.font.width(text) / 2 + 3;
        graphics.fill(this.centerX - half, y - 1, this.centerX + half, y + 9, 0xA0000000);
        graphics.drawCenteredString(this.font, text, this.centerX, y, color);
    }

    private static String time(int seconds) {
        return String.format("%d:%02d", seconds / 60, seconds % 60);
    }

    private void drawSlice(GuiGraphics graphics, int index, boolean over, boolean cooling) {
        WormForm form = WormForm.byIndex(index);
        Adapt.Refusal refusal = refusal(index);
        boolean current = refusal == Adapt.Refusal.CURRENT;
        boolean free = refusal == Adapt.Refusal.NONE && !cooling;
        int fill = free || current ? PANEL : PANEL_REFUSED;
        if (over && free) {
            fill = HudBars.mix(fill, 0xE0000000 | form.color, 0.35f);
        }
        float from = (index - 0.5f) * SLICE + GAP;
        float to = (index + 0.5f) * SLICE - GAP;
        int far = over && free ? this.outer + 4 : this.outer;
        arc(graphics, this.inner, far, from, to, fill);
        int border = current || over && free ? 0xFF000000 | form.color : 0x60FFFFFF;
        arc(graphics, far, far + (current ? 3 : 1.5f), from, to, border);
    }

    // Um pedaço de anel. Os vértices na ordem do GuiGraphics.fill (o RenderType.gui não desenha o lado de trás)
    private void arc(GuiGraphics graphics, float near, float far, float from, float to, int color) {
        Matrix4f pose = graphics.pose().last().pose();
        VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.gui());
        for (int i = 0; i < ARC_STEPS; i++) {
            float a = Mth.lerp((float) i / ARC_STEPS, from, to);
            float b = Mth.lerp((float) (i + 1) / ARC_STEPS, from, to);
            point(buffer, pose, far, a, color);
            point(buffer, pose, near, a, color);
            point(buffer, pose, near, b, color);
            point(buffer, pose, far, b, color);
        }
    }

    private void point(VertexConsumer buffer, Matrix4f pose, float radius, float angle, int color) {
        buffer.addVertex(pose, this.centerX + (float) Math.sin(angle) * radius,
                this.centerY - (float) Math.cos(angle) * radius, 0.0f).setColor(color);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
