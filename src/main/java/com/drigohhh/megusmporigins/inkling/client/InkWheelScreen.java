package com.drigohhh.megusmporigins.inkling.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.client.HudBars;
import com.drigohhh.megusmporigins.inkling.Darken.Option;
import com.drigohhh.megusmporigins.inkling.Darken.Refusal;
import com.drigohhh.megusmporigins.inkling.InkZone;
import com.drigohhh.megusmporigins.inkling.Inkling;
import com.drigohhh.megusmporigins.network.InkChoicePayload;
import com.drigohhh.megusmporigins.network.InkMenuPayload;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Locale;

// O menu do Escurecer (aberto pelo InkMenuPayload): cinco manchas de tinta ligadas à do meio, uma por opção. Clicar numa
// (ou apertar o número dela) pede a opção ao servidor e fecha; Esc fecha sem escolher.
// - A mancha do meio é a área escolhida: quanto dela está pintado, se está fechada, a que distância está. Com duas áreas,
//   clicar nela (ou Tab) troca de área.
// - A opção ligada pulsa em roxo; a que não pode agora fica apagada, e o motivo aparece embaixo ao passar o mouse.
// Tudo é desenhado aqui (InkDraw), sem escurecer nem borrar o mundo: dá para abrir no meio de uma luta.
public class InkWheelScreen extends Screen {
    private static final Option[] OPTIONS = Option.values();
    private static final ResourceLocation[] ICONS = new ResourceLocation[OPTIONS.length];
    private static final int ICON = 32;
    private static final int TEXT_WIDTH = 250;
    private static final float OPEN_TICKS = 7.0f;

    static {
        for (Option option : OPTIONS) {
            ICONS[option.ordinal()] = MeguSMPOrigins.id("textures/gui/inkling/" + name(option) + ".png");
        }
    }

    private final InkMenuPayload state;
    private final long closeReadyAt;
    private final long tsunamiReadyAt;
    // O quanto cada mancha está crescida (1 = com o mouse em cima)
    private final float[] swell = new float[OPTIONS.length];
    private final long openedAt = System.nanoTime();
    private long drawnAt = this.openedAt;
    private int zone;
    private int centerX;
    private int centerY;
    private float reach;
    private float petal;
    private float heart;

    private InkWheelScreen(InkMenuPayload state, long now) {
        super(Component.translatable("screen.megusmp_origins.ink_menu.title"));
        this.state = state;
        this.closeReadyAt = now + state.closeCooldown();
        this.tsunamiReadyAt = now + state.tsunamiCooldown();
    }

    public static void open(InkMenuPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null && !payload.zones().isEmpty()
                && payload.zones().stream().allMatch(zone -> zone.refusals().size() == OPTIONS.length)) {
            minecraft.setScreen(new InkWheelScreen(payload, minecraft.level.getGameTime()));
        }
    }

    private static String name(Option option) {
        return option.name().toLowerCase(Locale.ROOT);
    }

    @Override
    protected void init() {
        this.reach = Mth.clamp(this.height * 0.27f, 58.0f, 84.0f);
        this.petal = this.reach * 0.43f;
        this.heart = this.reach * 0.50f;
        this.centerX = this.width / 2;
        this.centerY = (int) (this.height / 2.0f - 8);
    }

    private InkMenuPayload.Zone shown() {
        return this.state.zones().get(this.zone);
    }

    private Refusal refusal(int option) {
        return Refusal.byIndex(shown().refusals().get(option));
    }

    // Os segundos que faltam da recarga daquela opção
    private int secondsLeft(int option) {
        long readyAt = OPTIONS[option] == Option.CLOSE && !shown().closed() ? this.closeReadyAt
                : OPTIONS[option] == Option.TSUNAMI ? this.tsunamiReadyAt : 0L;
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level == null ? 0 : (int) Math.max(0L, (readyAt - minecraft.level.getGameTime() + 19) / 20);
    }

    private boolean canChoose(int option) {
        Refusal refusal = refusal(option);
        return refusal == Refusal.NONE || refusal == Refusal.COOLDOWN && secondsLeft(option) == 0;
    }

    private boolean isOn(int option) {
        InkZone.Mode mode = InkZone.Mode.values()[Math.floorMod(shown().mode(), InkZone.Mode.values().length)];
        return switch (OPTIONS[option]) {
            case CLOSE -> shown().closed();
            case TSUNAMI -> false;
            case SOLDIERS -> mode == InkZone.Mode.SOLDIERS;
            case TRAVEL -> mode == InkZone.Mode.TRAVEL;
            case DISCARD -> mode == InkZone.Mode.DISCARD;
        };
    }

    // ===== Onde está cada coisa =====

    private float petalX(int option) {
        return this.centerX + Mth.sin(option * Mth.TWO_PI / OPTIONS.length) * this.reach;
    }

    private float petalY(int option) {
        return this.centerY - Mth.cos(option * Mth.TWO_PI / OPTIONS.length) * this.reach;
    }

    // A opção embaixo do mouse; -1 = nenhuma
    private int hovered(double mouseX, double mouseY) {
        for (int i = 0; i < OPTIONS.length; i++) {
            if (Mth.square(mouseX - petalX(i)) + Mth.square(mouseY - petalY(i)) <= this.petal * this.petal) {
                return i;
            }
        }
        return -1;
    }

    private boolean isOverHeart(double mouseX, double mouseY) {
        return Mth.square(mouseX - this.centerX) + Mth.square(mouseY - this.centerY) <= this.heart * this.heart;
    }

    // ===== Escolher =====

    private boolean choose(int option) {
        if (option < 0 || option >= OPTIONS.length || !canChoose(option)) {
            return false;
        }
        // O servidor confere de novo e avisa o que for preciso
        PacketDistributor.sendToServer(new InkChoicePayload(shown().id(), (byte) option));
        play(0.6f);
        onClose();
        return true;
    }

    private void switchZone() {
        if (this.state.zones().size() > 1) {
            this.zone = (this.zone + 1) % this.state.zones().size();
            play(1.1f);
        }
    }

    private static void play(float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.SLIME_SQUISH_SMALL, pitch, 0.6f));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            if (choose(hovered(mouseX, mouseY))) {
                return true;
            }
            if (isOverHeart(mouseX, mouseY)) {
                switchZone();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_TAB) {
            switchZone();
            return true;
        }
        return choose(keyCode - GLFW.GLFW_KEY_1) || super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void tick() {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me == null || !me.isAlive() || !Inkling.isInkling(me)) {
            onClose();
        }
    }

    // ===== Desenhar =====

    private float time() {
        return (System.nanoTime() - this.openedAt) / 50_000_000.0f;
    }

    private float openness(int option) {
        return InkDraw.pop((time() - option * 0.7f) / OPEN_TICKS);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        float time = time();
        long now = System.nanoTime();
        float passed = Math.min(5.0f, (now - this.drawnAt) / 50_000_000.0f);
        this.drawnAt = now;
        int over = hovered(mouseX, mouseY);
        InkDraw.drips(graphics, this.width, Mth.clamp(time / 9.0f, 0.0f, 1.0f), time);
        for (int i = 0; i < OPTIONS.length; i++) {
            this.swell[i] = Mth.clamp(this.swell[i] + (i == over && canChoose(i) ? 0.35f : -0.25f) * passed, 0.0f, 1.0f);
            drawPetal(graphics, i, time);
        }
        float heart = this.heart * InkDraw.pop(time / OPEN_TICKS);
        InkDraw.glossy(graphics, this.centerX, this.centerY, heart, 11, time, InkDraw.INK, InkDraw.VIOLET_DIM);
        if (this.state.zones().size() > 1 && isOverHeart(mouseX, mouseY)) {
            InkDraw.ring(graphics, this.centerX, this.centerY, heart, 0.96f, 1.03f, 11, time, InkDraw.VIOLET);
        }
        graphics.flush();
    }

    private void drawPetal(GuiGraphics graphics, int option, float time) {
        float open = openness(option);
        boolean free = canChoose(option);
        boolean on = isOn(option);
        float x = Mth.lerp(open, this.centerX, petalX(option));
        float y = Mth.lerp(open, this.centerY, petalY(option));
        float radius = this.petal * Math.max(0.05f, open) * (1.0f + 0.13f * this.swell[option]);
        int ink = free || on ? InkDraw.INK : InkDraw.INK_DIM;
        InkDraw.neck(graphics, this.centerX, this.centerY, x, y, radius * 0.52f, 0.34f, ink);
        if (on || this.swell[option] > 0.0f) {
            float glow = on ? 0.65f + 0.35f * Mth.sin(time * 0.22f) : this.swell[option];
            InkDraw.ring(graphics, x, y, radius, 0.94f, 1.05f, option, time, InkDraw.withAlpha(InkDraw.VIOLET, glow));
        }
        InkDraw.glossy(graphics, x, y, radius, option, time, ink,
                HudBars.mix(InkDraw.VIOLET_DIM, InkDraw.VIOLET, this.swell[option]));
        // Gotas soltas em volta da mancha
        for (int i = 0; i < 2; i++) {
            float angle = option * 2.1f + i * 2.6f + 0.1f * Mth.sin(time * 0.04f + i);
            float away = radius * (1.18f + 0.12f * i);
            InkDraw.blob(graphics, x + Mth.sin(angle) * away, y - Mth.cos(angle) * away, radius * (0.11f - 0.03f * i), option + i,
                    time, ink);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        if (time() < OPEN_TICKS * 0.6f) {
            return;
        }
        int over = hovered(mouseX, mouseY);
        for (int i = 0; i < OPTIONS.length; i++) {
            drawOption(graphics, i);
        }
        drawHeart(graphics);
        int top = Math.round(this.centerY - this.reach - this.petal) - 16;
        graphics.drawCenteredString(this.font, this.title, this.centerX, Math.max(4, top), InkDraw.TEXT);
        if (over >= 0) {
            drawHint(graphics, over);
        }
    }

    private void drawOption(GuiGraphics graphics, int option) {
        int x = Math.round(petalX(option));
        int y = Math.round(petalY(option));
        boolean free = canChoose(option);
        boolean on = isOn(option);
        int seconds = secondsLeft(option);
        float size = Math.min(1.0f, this.petal / 34.0f) * (1.0f + 0.1f * this.swell[option]);
        graphics.pose().pushPose();
        graphics.pose().translate(x, y - 4, 0.0f);
        graphics.pose().scale(size, size, 1.0f);
        RenderSystem.enableBlend();
        graphics.setColor(1.0f, 1.0f, 1.0f, free || on ? 1.0f : 0.35f);
        graphics.blit(ICONS[option], -ICON / 2, -ICON / 2, 0, 0, ICON, ICON, ICON, ICON);
        graphics.setColor(1.0f, 1.0f, 1.0f, 1.0f);
        graphics.pose().popPose();
        if (seconds > 0) {
            graphics.drawCenteredString(this.font, time(seconds), x, y - 8, InkDraw.TEXT_BAD);
        }
        graphics.drawCenteredString(this.font, String.valueOf(option + 1), x, Math.round(y + this.petal * 0.48f),
                on ? InkDraw.VIOLET : free ? InkDraw.TEXT : InkDraw.TEXT_DIM);
    }

    private void drawHeart(GuiGraphics graphics) {
        InkMenuPayload.Zone zone = shown();
        List<InkMenuPayload.Zone> zones = this.state.zones();
        heartLine(graphics, Component.translatable("screen.megusmp_origins.ink_menu.zone", this.zone + 1, zones.size()), -18,
                InkDraw.TEXT);
        heartLine(graphics, Component.literal(zone.percent() + "%"), -7, InkDraw.VIOLET);
        Component place = zone.distance() < 0 ? Component.literal(zone.place())
                : zone.distance() == 0 ? Component.translatable("screen.megusmp_origins.ink_menu.here")
                : Component.translatable("screen.megusmp_origins.ink_menu.distance", zone.distance());
        heartLine(graphics, place, 4, InkDraw.TEXT_DIM);
        if (zones.size() > 1) {
            heartLine(graphics, Component.literal("⇄"), 15, InkDraw.TEXT);
        }
    }

    // Uma linha da mancha do meio, encolhida se passar da largura dela naquela altura
    private void heartLine(GuiGraphics graphics, Component text, int y, int color) {
        InkDraw.fitted(graphics, this.font, text, this.centerX, this.centerY + y,
                InkDraw.chord(this.heart * 0.9f, Math.max(Math.abs(y), Math.abs(y + 8))), color);
    }

    // Embaixo: o nome da opção, o que ela faz e, se ela não pode agora, o motivo
    private void drawHint(GuiGraphics graphics, int option) {
        String key = "screen.megusmp_origins.ink_menu." + name(OPTIONS[option]);
        boolean on = isOn(option);
        List<FormattedCharSequence> hint = this.font.split(Component.translatable(key + ".hint"), TEXT_WIDTH);
        int height = (hint.size() + (canChoose(option) ? 1 : 2)) * 10;
        // Embaixo das manchas; numa tela baixa, encostado no fim dela
        int y = Math.min(Math.round(this.centerY + this.reach + this.petal * 0.85f) + 6, this.height - height - 2);
        y = line(graphics, Component.translatable(on ? key + ".stop" : key), y, InkDraw.VIOLET);
        for (FormattedCharSequence part : hint) {
            background(graphics, this.font.width(part), y);
            graphics.drawCenteredString(this.font, part, this.centerX, y, InkDraw.TEXT);
            y += 10;
        }
        Refusal refusal = refusal(option);
        if (!canChoose(option)) {
            line(graphics, Component.translatable("message.megusmp_origins.inkling.refusal." + refusal.name().toLowerCase(Locale.ROOT)),
                    y, InkDraw.TEXT_BAD);
        }
    }

    private int line(GuiGraphics graphics, Component text, int y, int color) {
        background(graphics, this.font.width(text), y);
        graphics.drawCenteredString(this.font, text, this.centerX, y, color);
        return y + 10;
    }

    // Atrás do texto está o mundo, que pode ser neve ou céu
    private void background(GuiGraphics graphics, int width, int y) {
        graphics.fill(this.centerX - width / 2 - 4, y - 1, this.centerX + width / 2 + 4, y + 9, 0xB4080510);
    }

    private static String time(int seconds) {
        return seconds < 60 ? seconds + "s" : String.format("%d:%02d", seconds / 60, seconds % 60);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
