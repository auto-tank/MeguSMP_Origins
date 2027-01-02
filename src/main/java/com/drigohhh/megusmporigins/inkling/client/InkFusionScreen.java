package com.drigohhh.megusmporigins.inkling.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.network.InkFusionAnswerPayload;
import com.drigohhh.megusmporigins.network.InkFusionInvitePayload;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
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

// O convite da Fusão à Tinta (InkFusionInvitePayload), para o jogador que o Inkling escolheu: uma mancha com os Brincos de
// Tinta pendurados e as duas respostas, em manchas menores. Esc ou deixar o tempo acabar é recusar. Nos primeiros
// LOCK_TICKS ninguém responde: a tela pode abrir no meio de uma luta, com o dedo no clique.
public class InkFusionScreen extends Screen {
    private static final ResourceLocation EARRINGS = MeguSMPOrigins.id("textures/gui/inkling/earrings.png");
    private static final int EARRINGS_SIZE = 64;
    private static final float OPEN_TICKS = 8.0f;
    private static final float LOCK_TICKS = 14.0f;

    private final InkFusionInvitePayload invite;
    private final long openedAt = System.nanoTime();
    private boolean answered;
    private int centerX;
    private int centerY;
    private float radius;
    private float button;

    private InkFusionScreen(InkFusionInvitePayload invite) {
        super(Component.translatable("screen.megusmp_origins.ink_fusion.title"));
        this.invite = invite;
    }

    public static void open(InkFusionInvitePayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null) {
            return;
        }
        if (me.containerMenu != me.inventoryMenu) {
            me.closeContainer();
        }
        minecraft.setScreen(new InkFusionScreen(payload));
    }

    @Override
    protected void init() {
        this.radius = Mth.clamp(this.height * 0.36f, 84.0f, 108.0f);
        this.button = this.radius * 0.30f;
        this.centerX = this.width / 2;
        this.centerY = this.height / 2 - 12;
    }

    private float time() {
        return (System.nanoTime() - this.openedAt) / 50_000_000.0f;
    }

    private float buttonX(boolean accept) {
        return this.centerX + (accept ? -1 : 1) * this.radius * 0.56f;
    }

    private float buttonY() {
        return this.centerY + this.radius * 0.86f;
    }

    private boolean isOver(boolean accept, double mouseX, double mouseY) {
        return Mth.square(mouseX - buttonX(accept)) + Mth.square(mouseY - buttonY()) <= this.button * this.button;
    }

    private void answer(boolean accept) {
        if (!this.answered) {
            this.answered = true;
            PacketDistributor.sendToServer(new InkFusionAnswerPayload(this.invite.invite(), accept));
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.SLIME_SQUISH,
                    accept ? 0.6f : 1.2f, 0.7f));
        }
    }

    // Por qualquer caminho (Esc, outra tela): sem resposta é não
    @Override
    public void removed() {
        answer(false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int mouseButton) {
        if (mouseButton == GLFW.GLFW_MOUSE_BUTTON_LEFT && time() >= LOCK_TICKS) {
            for (boolean accept : new boolean[] {true, false}) {
                if (isOver(accept, mouseX, mouseY)) {
                    answer(accept);
                    onClose();
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    public void tick() {
        LocalPlayer me = Minecraft.getInstance().player;
        if (time() > this.invite.ticks() || me == null || !me.isAlive()) {
            onClose();
        }
    }

    // ===== Desenhar =====

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        float time = time();
        float open = InkDraw.pop(time / OPEN_TICKS);
        InkDraw.drips(graphics, this.width, Mth.clamp(time / 10.0f, 0.0f, 1.0f), time);
        for (boolean accept : new boolean[] {true, false}) {
            InkDraw.neck(graphics, this.centerX, this.centerY, Mth.lerp(open, this.centerX, buttonX(accept)),
                    Mth.lerp(open, this.centerY, buttonY()), this.button * 0.7f, 0.55f, InkDraw.INK);
        }
        InkDraw.glossy(graphics, this.centerX, this.centerY, this.radius * open, 23, time, InkDraw.INK, InkDraw.VIOLET_DIM);
        for (boolean accept : new boolean[] {true, false}) {
            boolean over = time >= LOCK_TICKS && isOver(accept, mouseX, mouseY);
            float x = Mth.lerp(open, this.centerX, buttonX(accept));
            float y = Mth.lerp(open, this.centerY, buttonY());
            float size = this.button * Math.max(0.05f, open) * (over ? 1.12f : 1.0f);
            int edge = accept ? InkDraw.VIOLET : InkDraw.TEXT_BAD;
            InkDraw.ring(graphics, x, y, size, 0.92f, 1.06f, accept ? 3 : 7, time, InkDraw.withAlpha(edge, over ? 1.0f : 0.45f));
            InkDraw.glossy(graphics, x, y, size, accept ? 3 : 7, time, 0xFF0B0710, InkDraw.VIOLET_DIM);
        }
        graphics.flush();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        float time = time();
        if (time < OPEN_TICKS * 0.6f) {
            return;
        }
        drawEarrings(graphics, time);
        int y = this.centerY - 4;
        graphics.drawCenteredString(this.font, this.title, this.centerX, y, InkDraw.VIOLET);
        drawQuestion(graphics, y + 12);
        int seconds = (int) Math.ceil((this.invite.ticks() - time) / 20.0f);
        graphics.drawCenteredString(this.font, Math.max(0, seconds) + "s", this.centerX, Math.round(buttonY()) - 4, InkDraw.TEXT_DIM);
        int color = time < LOCK_TICKS ? InkDraw.TEXT_DIM : InkDraw.TEXT;
        graphics.drawCenteredString(this.font, Component.translatable("screen.megusmp_origins.ink_fusion.accept"),
                Math.round(buttonX(true)), Math.round(buttonY()) - 4, color);
        graphics.drawCenteredString(this.font, Component.translatable("screen.megusmp_origins.ink_fusion.refuse"),
                Math.round(buttonX(false)), Math.round(buttonY()) - 4, color);
    }

    // O pedido, na maior letra que couber dentro da mancha, acima dos botões
    private void drawQuestion(GuiGraphics graphics, int top) {
        Component question = Component.translatable("screen.megusmp_origins.ink_fusion.question", this.invite.hostName());
        int from = top - this.centerY;
        float scale = 1.0f;
        List<FormattedCharSequence> lines = List.of();
        for (; scale > 0.55f; scale -= 0.1f) {
            int room = Math.max(1, (int) ((this.radius * 0.64f - from) / (10.0f * scale)));
            for (int count = 1; count <= room; count++) {
                float width = InkDraw.chord(this.radius * 0.84f, from + count * 10.0f * scale);
                lines = this.font.split(question, Math.max(20, (int) (width / scale)));
                if (lines.size() <= count) {
                    break;
                }
            }
            if (lines.size() <= room) {
                break;
            }
        }
        graphics.pose().pushPose();
        graphics.pose().translate(this.centerX, top, 0.0f);
        graphics.pose().scale(scale, scale, 1.0f);
        for (int i = 0; i < lines.size(); i++) {
            graphics.drawCenteredString(this.font, lines.get(i), 0, i * 10, InkDraw.TEXT);
        }
        graphics.pose().popPose();
    }

    // Os dois brincos, pendurados no alto da mancha, balançando
    private void drawEarrings(GuiGraphics graphics, float time) {
        int half = EARRINGS_SIZE / 2;
        float y = this.centerY - this.radius * 0.74f;
        RenderSystem.enableBlend();
        for (int i = 0; i < 2; i++) {
            graphics.pose().pushPose();
            graphics.pose().translate(this.centerX + (i == 0 ? -19 : 19), y, 0.0f);
            graphics.pose().mulPose(Axis.ZP.rotationDegrees(9.0f * Mth.sin(time * 0.13f + i * 0.9f)));
            graphics.blit(EARRINGS, -half / 2, 0, half, EARRINGS_SIZE, i * half, 0, half, EARRINGS_SIZE, EARRINGS_SIZE, EARRINGS_SIZE);
            graphics.pose().popPose();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
