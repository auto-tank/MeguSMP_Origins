package com.drigohhh.megusmporigins.mercenario.client;

import com.drigohhh.megusmporigins.mercenario.Ledger;
import com.drigohhh.megusmporigins.mercenario.Mercenary;
import com.drigohhh.megusmporigins.network.LedgerMenuPayload;
import com.drigohhh.megusmporigins.network.LedgerPayPayload;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

// O Livro de Contas do Mercenário (a tecla 2; o estado vem do LedgerMenuPayload): um livro-caixa aberto, todo desenhado
// aqui (capa de couro costurada, cantoneiras, páginas pautadas com a margem vermelha dupla), sem textura nenhuma.
// - Página da esquerda: o modo (o mouse em cima explica os três), o preço e a cobrança: sem ela, a contagem até a
//   próxima; aberta, o carimbo pulsando, a barra dos abates, as esmeraldas e o tempo até a próxima penalidade, e o
//   botão de pagar com as esmeraldas do inventário (LedgerPayPayload).
// - Página da direita, em duas fitas marcadoras: as Penalidades (as que já vieram em vermelho, a próxima marcada) e o
//   Registro (quem pagou a última, as vidas cobradas e como um aliado paga).
// O tempo corre aqui mesmo, pelo gameTime do cliente; o servidor manda o estado de novo a cada abate, pagamento,
// cobrança e penalidade. Abre com uma animação curta e não pausa o jogo.
public class LedgerScreen extends Screen {
    private static final int PAGE_W = 156;
    private static final int PAGE_H = 200;
    private static final int SPINE = 6;
    private static final int COVER = 7;
    private static final int BOOK_W = PAGE_W * 2 + SPINE;
    // Onde o texto começa dentro da página (depois da margem vermelha) e a largura dele
    private static final int MARGIN = 22;
    private static final int TEXT_W = PAGE_W - MARGIN - 10;
    // A pauta: uma linha de texto por linha da pauta
    private static final int LINE = 11;
    private static final int FIRST_LINE = 26;
    private static final int OPEN_TICKS = 6;
    private static final int PAID_FLASH_TICKS = 40;
    private static final int BUTTON_H = 18;
    private static final int RIBBON_W = 64;
    private static final int RIBBON_UP = 13;

    private static final int COVER_EDGE = 0xFF140A04;
    private static final int COVER_TOP = 0xFF4E2D16;
    private static final int COVER_BOTTOM = 0xFF2E190B;
    private static final int STITCH = 0xFFC9A66B;
    private static final int BRASS = 0xFFB8913F;
    private static final int BRASS_DARK = 0xFF6E5020;
    private static final int SPINE_COLOR = 0xFF1E1007;
    private static final int PAPER_TOP = 0xFFF4E8CB;
    private static final int PAPER_BOTTOM = 0xFFE4D1A3;
    private static final int PAPER_EDGE = 0xFFB9A273;
    private static final int RULE = 0x38805A30;
    private static final int MARGIN_RED = 0x70B02828;
    private static final int INK = 0xFF2A1A0E;
    private static final int INK_SOFT = 0xFF6B5034;
    private static final int FADED = 0xFFA8926F;
    private static final int RED_INK = 0x9B1C1C;
    private static final int GREEN_INK = 0x2E6B2E;
    private static final int[] MODE_COLORS = {0xFF2E6B2E, 0xFF9A6A12, 0xFF9B1C1C};
    private static final int[] RIBBON_COLORS = {0xFF8E2323, 0xFF2F5E33};

    private static final ItemStack EMERALD = new ItemStack(Items.EMERALD);

    private enum Tab { PENALTIES, RECORD }

    private LedgerMenuPayload state;
    private long receivedAt;
    private int ticks;
    private float shownKills;
    private int paidFlash;
    private boolean waiting;
    private Tab tab = Tab.PENALTIES;

    private LedgerScreen(LedgerMenuPayload state) {
        super(Component.literal("Livro de Contas"));
        accept(state);
        this.shownKills = state.kills();
    }

    // O pacote: abre o livro (a tecla) ou só atualiza o que está aberto
    public static void receive(LedgerMenuPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        if (payload.open()) {
            minecraft.setScreen(new LedgerScreen(payload));
        } else if (minecraft.screen instanceof LedgerScreen screen) {
            screen.accept(payload);
        }
    }

    private void accept(LedgerMenuPayload payload) {
        boolean wasOpen = this.state != null && Ledger.isOpen(this.state.mode(), cycle());
        this.state = payload;
        this.receivedAt = gameTime();
        this.waiting = false;
        if (wasOpen && !Ledger.isOpen(payload.mode(), payload.cycle())) {
            this.paidFlash = PAID_FLASH_TICKS;
        }
    }

    private static long gameTime() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level == null ? 0L : minecraft.level.getGameTime();
    }

    private int elapsed() {
        return (int) Mth.clamp(gameTime() - this.receivedAt, 0L, Integer.MAX_VALUE / 2);
    }

    private int cycle() {
        return this.state.cycle() + elapsed();
    }

    private int mode() {
        return Mth.clamp(this.state.mode(), Ledger.PACIFIC, Ledger.AGGRESSIVE);
    }

    private static int emeraldsHeld() {
        Player player = Minecraft.getInstance().player;
        return player == null ? 0 : player.getInventory().countItem(Items.EMERALD);
    }

    private int left() {
        return (this.width - BOOK_W) / 2;
    }

    private int top() {
        return (this.height - PAGE_H) / 2 + RIBBON_UP / 2;
    }

    private int rightPage() {
        return left() + PAGE_W + SPINE;
    }

    private float openProgress(float partialTick) {
        float t = Math.min(1.0f, (this.ticks + partialTick) / OPEN_TICKS);
        return 1.0f - (1.0f - t) * (1.0f - t) * (1.0f - t);
    }

    @Override
    public void tick() {
        this.ticks++;
        this.shownKills += (this.state.kills() - this.shownKills) * 0.3f;
        if (this.paidFlash > 0) {
            this.paidFlash--;
        }
        Player player = Minecraft.getInstance().player;
        if (player == null || !Mercenary.isMercenary(player)) {
            onClose();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ===== Desenho =====

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        float open = openProgress(partialTick);
        PoseStack pose = graphics.pose();
        pose.pushPose();
        float centerX = this.width / 2.0f;
        float centerY = this.height / 2.0f;
        pose.translate(centerX, centerY, 0);
        pose.scale(0.25f + 0.75f * open, 0.9f + 0.1f * open, 1.0f);
        pose.translate(-centerX, -centerY, 0);

        int left = left();
        int top = top();
        drawCover(graphics, left, top);
        drawRibbons(graphics, top, mouseX, mouseY);
        drawPage(graphics, left, top, true);
        drawPage(graphics, rightPage(), top, false);
        drawLeftPage(graphics, left, top, mouseX, mouseY, partialTick);
        if (this.tab == Tab.PENALTIES) {
            drawPenalties(graphics, rightPage(), top);
        } else {
            drawRecord(graphics, rightPage(), top);
        }
        drawClose(graphics, top, mouseX, mouseY);
        pose.popPose();

        if (open >= 1.0f && isOverMode(mouseX, mouseY)) {
            graphics.renderComponentTooltip(this.font, modeTooltip(), mouseX, mouseY);
        }
    }

    private void drawCover(GuiGraphics graphics, int left, int top) {
        int x1 = left - COVER;
        int y1 = top - COVER;
        int x2 = left + BOOK_W + COVER;
        int y2 = top + PAGE_H + COVER;
        graphics.fill(x1 - 1, y1 - 1, x2 + 1, y2 + 1, COVER_EDGE);
        graphics.fillGradient(x1, y1, x2, y2, COVER_TOP, COVER_BOTTOM);
        // A costura em volta
        for (int x = x1 + 5; x < x2 - 6; x += 6) {
            graphics.fill(x, y1 + 2, x + 3, y1 + 3, STITCH);
            graphics.fill(x, y2 - 3, x + 3, y2 - 2, STITCH);
        }
        for (int y = y1 + 5; y < y2 - 6; y += 6) {
            graphics.fill(x1 + 2, y, x1 + 3, y + 3, STITCH);
            graphics.fill(x2 - 3, y, x2 - 2, y + 3, STITCH);
        }
        corner(graphics, x1 - 1, y1 - 1, false, false);
        corner(graphics, x2 + 1, y1 - 1, true, false);
        corner(graphics, x1 - 1, y2 + 1, false, true);
        corner(graphics, x2 + 1, y2 + 1, true, true);
        int spine = left + PAGE_W;
        graphics.fill(spine, top - 3, spine + SPINE, top + PAGE_H + 3, SPINE_COLOR);
    }

    // Uma cantoneira de latão em L; (x, y) é o canto de fora
    private static void corner(GuiGraphics graphics, int x, int y, boolean flipX, boolean flipY) {
        int dx = flipX ? -1 : 1;
        int dy = flipY ? -1 : 1;
        rect(graphics, x, y, x + dx * 11, y + dy * 4, BRASS_DARK);
        rect(graphics, x, y, x + dx * 4, y + dy * 11, BRASS_DARK);
        rect(graphics, x + dx, y + dy, x + dx * 10, y + dy * 3, BRASS);
        rect(graphics, x + dx, y + dy, x + dx * 3, y + dy * 10, BRASS);
    }

    // fill com os cantos em qualquer ordem
    private static void rect(GuiGraphics graphics, int x1, int y1, int x2, int y2, int color) {
        graphics.fill(Math.min(x1, x2), Math.min(y1, y2), Math.max(x1, x2), Math.max(y1, y2), color);
    }

    private static void drawPage(GuiGraphics graphics, int x, int top, boolean leftPage) {
        graphics.fillGradient(x, top, x + PAGE_W, top + PAGE_H, PAPER_TOP, PAPER_BOTTOM);
        // A borda das folhas, do lado de fora
        int outer = leftPage ? x : x + PAGE_W - 1;
        int inner = leftPage ? 1 : -1;
        graphics.fill(outer, top, outer + 1, top + PAGE_H, PAPER_EDGE);
        graphics.fill(outer + inner * 2, top + 1, outer + inner * 2 + 1, top + PAGE_H - 1, PAPER_EDGE & 0x80FFFFFF);
        // A pauta e a margem vermelha dupla do livro-caixa
        for (int y = top + FIRST_LINE + 8; y < top + PAGE_H - 6; y += LINE) {
            graphics.fill(x + 6, y, x + PAGE_W - 6, y + 1, RULE);
        }
        int margin = x + MARGIN - 6;
        graphics.fill(margin, top + 3, margin + 1, top + PAGE_H - 3, MARGIN_RED);
        graphics.fill(margin + 2, top + 3, margin + 3, top + PAGE_H - 3, MARGIN_RED);
        // A sombra da lombada
        for (int i = 0; i < 12; i++) {
            int alpha = (int) (80 * (1.0f - i / 12.0f));
            int column = leftPage ? x + PAGE_W - 1 - i : x + i;
            graphics.fill(column, top, column + 1, top + PAGE_H, alpha << 24 | 0x3A2410);
        }
    }

    private void header(GuiGraphics graphics, int pageX, int top, String text) {
        Component title = Component.literal(text).withStyle(ChatFormatting.BOLD);
        int x = pageX + MARGIN;
        graphics.drawString(this.font, title, x + (TEXT_W - this.font.width(title)) / 2, top + 8, INK, false);
        graphics.fill(x, top + 19, x + TEXT_W, top + 20, INK_SOFT);
        graphics.fill(x, top + 21, x + TEXT_W, top + 22, INK_SOFT);
    }

    // Escreve na pauta, quebrando as linhas; devolve onde a próxima linha começa
    private int write(GuiGraphics graphics, Component text, int x, int y, int width, int color) {
        for (FormattedCharSequence line : this.font.split(text, width)) {
            graphics.drawString(this.font, line, x, y, color, false);
            y += LINE;
        }
        return y;
    }

    private int writeCentered(GuiGraphics graphics, Component text, int x, int y, int width, int color) {
        for (FormattedCharSequence line : this.font.split(text, width)) {
            graphics.drawString(this.font, line, x + (width - this.font.width(line)) / 2, y, color, false);
            y += LINE;
        }
        return y;
    }

    private static void drawIcon(GuiGraphics graphics, ItemStack stack, int x, int y) {
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(0.625f, 0.625f, 1.0f);
        graphics.renderItem(stack, 0, 0);
        pose.popPose();
    }

    // Um carimbo torto: o texto dentro de uma moldura dupla
    private void stamp(GuiGraphics graphics, String text, int centerX, int centerY, int rgb, float alpha, float angle) {
        int color = Mth.clamp((int) (alpha * 255), 8, 255) << 24 | rgb;
        Component label = Component.literal(text).withStyle(ChatFormatting.BOLD);
        int width = this.font.width(label);
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(centerX, centerY, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(angle));
        pose.scale(1.15f, 1.15f, 1.0f);
        graphics.renderOutline(-width / 2 - 5, -8, width + 10, 16, color);
        graphics.renderOutline(-width / 2 - 3, -6, width + 6, 12, color);
        graphics.drawString(this.font, label, -width / 2, -4, color, false);
        pose.popPose();
    }

    private static String clock(int ticks) {
        int seconds = (Math.max(0, ticks) + 19) / 20;
        return String.format("%d:%02d", seconds / 60, seconds % 60);
    }

    // ===== A página da esquerda: a cobrança =====

    private int modeLineY(int top) {
        return top + FIRST_LINE + 3 * LINE;
    }

    private boolean isOverMode(int mouseX, int mouseY) {
        int x = left() + MARGIN;
        int y = modeLineY(top());
        return mouseX >= x && mouseX < x + TEXT_W && mouseY >= y - 2 && mouseY < y + 9;
    }

    private static List<Component> modeTooltip() {
        List<Component> lines = new ArrayList<>();
        for (int mode = Ledger.PACIFIC; mode <= Ledger.AGGRESSIVE; mode++) {
            int color = MODE_COLORS[mode] & 0xFFFFFF;
            lines.add(Component.literal(Ledger.MODE_NAMES[mode] + ": ").withStyle(style -> style.withColor(color))
                    .append(Component.literal("a cada " + Ledger.INTERVAL_TICKS[mode] / 1200 + " min, "
                            + Ledger.KILLS[mode] + " abates ou " + Ledger.EMERALDS[mode] + " esmeraldas")
                            .withStyle(ChatFormatting.GRAY)));
        }
        lines.add(Component.literal("Pagar desce um modo; abater um jogador sobe um.").withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    private void drawLeftPage(GuiGraphics graphics, int left, int top, int mouseX, int mouseY, float partialTick) {
        int x = left + MARGIN;
        int mode = mode();
        int cycle = cycle();
        int interval = Ledger.INTERVAL_TICKS[mode];
        boolean open = Ledger.isOpen(mode, cycle);
        int stage = Ledger.stage(mode, cycle);
        float time = this.ticks + partialTick;

        header(graphics, left, top, "Livro de Contas");
        int y = writeCentered(graphics, Component.literal("\"Uma vida foi poupada, agora cobre o preço.\"")
                .withStyle(ChatFormatting.ITALIC), x, top + FIRST_LINE, TEXT_W, INK_SOFT);

        // O modo, com os três selos
        y = modeLineY(top);
        Component modeName = Component.literal(Ledger.MODE_NAMES[mode]).withStyle(ChatFormatting.BOLD);
        int labelEnd = graphics.drawString(this.font, "Modo: ", x, y, INK, false);
        graphics.drawString(this.font, modeName, labelEnd, y, MODE_COLORS[mode], false);
        for (int i = 0; i < 3; i++) {
            int sx = x + TEXT_W - 26 + i * 9;
            graphics.renderOutline(sx, y, 7, 7, i <= mode ? MODE_COLORS[mode] : FADED);
            if (i <= mode) {
                graphics.fill(sx + 2, y + 2, sx + 5, y + 5, MODE_COLORS[mode]);
            }
        }
        y += LINE;
        graphics.drawString(this.font, "A cada " + interval / 1200 + " min:", x, y, INK_SOFT, false);
        y += LINE;
        int priceEnd = graphics.drawString(this.font, Ledger.KILLS[mode] + " abates ou " + Ledger.EMERALDS[mode],
                x, y, INK, false);
        drawIcon(graphics, EMERALD, priceEnd + 2, y - 1);
        y += 2 * LINE;

        int statusY = y;
        int price = Ledger.EMERALDS[mode];
        int held = emeraldsHeld();
        if (!open) {
            writeCentered(graphics, Component.literal("Próxima cobrança em"), x, y, TEXT_W, INK_SOFT);
            String countdown = clock(interval - cycle);
            PoseStack pose = graphics.pose();
            pose.pushPose();
            pose.translate(x + TEXT_W / 2.0f, y + LINE + 2, 0);
            pose.scale(2.0f, 2.0f, 1.0f);
            graphics.drawString(this.font, countdown, -this.font.width(countdown) / 2, 0, INK, false);
            pose.popPose();
            writeCentered(graphics, Component.literal("o tempo só corre com você no jogo"), x, y + 4 * LINE, TEXT_W, FADED);
        } else {
            float pulse = 0.72f + 0.28f * Mth.sin(time * 0.18f);
            stamp(graphics, "COBRANÇA ABERTA", x + TEXT_W / 2, y + 3, RED_INK, pulse, -6.0f);
            y += 2 * LINE - 2;
            int needed = Ledger.KILLS[mode];
            graphics.drawString(this.font, "Abates", x, y, INK, false);
            String count = Math.min(this.state.kills(), needed) + "/" + needed;
            graphics.drawString(this.font, count, x + TEXT_W - this.font.width(count), y, INK, false);
            int barY = y + 9;
            graphics.fill(x, barY, x + TEXT_W, barY + 5, 0x402A1A0E);
            int filled = (int) (TEXT_W * Mth.clamp(this.shownKills / needed, 0.0f, 1.0f));
            graphics.fill(x, barY, x + filled, barY + 5, 0xFF000000 | GREEN_INK);
            graphics.renderOutline(x - 1, barY - 1, TEXT_W + 2, 7, INK_SOFT);
            y += LINE + 4;
            int emeraldEnd = graphics.drawString(this.font, "ou " + price, x, y, INK, false);
            drawIcon(graphics, EMERALD, emeraldEnd + 2, y - 1);
            graphics.drawString(this.font, "(você tem " + held + ")", emeraldEnd + 14, y,
                    held >= price ? 0xFF000000 | GREEN_INK : INK_SOFT, false);
            y += LINE;
            String next = stage >= Ledger.MAX_STAGE ? "Penalidade máxima"
                    : "Penalidade " + (stage + 1) + " em " + clock(Ledger.STAGE_TICKS[stage] - (cycle - interval));
            graphics.drawString(this.font, next, x, y, 0xFF000000 | RED_INK, false);
        }
        if (this.paidFlash > 0) {
            stamp(graphics, "PAGO", x + TEXT_W / 2, statusY + 2 * LINE, GREEN_INK,
                    (float) this.paidFlash / PAID_FLASH_TICKS, -12.0f);
        }
        drawPayButton(graphics, x, top + PAGE_H - BUTTON_H - 8, open, price, held, mouseX, mouseY);
    }

    private boolean canPay(boolean open, int price, int held) {
        return open && held >= price && !this.waiting;
    }

    private boolean isOverButton(double mouseX, double mouseY) {
        int x = left() + MARGIN;
        int y = top() + PAGE_H - BUTTON_H - 8;
        return mouseX >= x && mouseX < x + TEXT_W && mouseY >= y && mouseY < y + BUTTON_H;
    }

    // O selo de cera: vermelho quando dá para pagar
    private void drawPayButton(GuiGraphics graphics, int x, int y, boolean open, int price, int held, int mouseX,
                               int mouseY) {
        boolean active = canPay(open, price, held);
        boolean hover = active && isOverButton(mouseX, mouseY);
        if (active) {
            graphics.fill(x - 1, y - 1, x + TEXT_W + 1, y + BUTTON_H + 1, 0xFF3A0C0C);
            graphics.fillGradient(x, y, x + TEXT_W, y + BUTTON_H, hover ? 0xFFA83030 : 0xFF8A2424,
                    hover ? 0xFF7A1C1C : 0xFF5E1515);
        } else {
            graphics.renderOutline(x - 1, y - 1, TEXT_W + 2, BUTTON_H + 2, FADED);
            graphics.fill(x, y, x + TEXT_W, y + BUTTON_H, 0x202A1A0E);
        }
        MutableComponent label;
        if (this.waiting) {
            label = Component.literal("Pagando...");
        } else if (!open) {
            label = Component.literal("Sem cobrança aberta");
        } else if (held < price) {
            label = Component.literal("Faltam " + (price - held) + " esmeraldas");
        } else {
            label = Component.literal("Pagar " + price + " esmeraldas").withStyle(ChatFormatting.BOLD);
        }
        int width = this.font.width(label) + (active ? 12 : 0);
        int textX = x + (TEXT_W - width) / 2;
        if (active) {
            drawIcon(graphics, EMERALD, textX, y + 4);
            textX += 12;
        }
        graphics.drawString(this.font, label, textX, y + 5, active ? 0xFFFFF4E0 : FADED, false);
    }

    // ===== A página da direita =====

    private void drawRibbons(GuiGraphics graphics, int top, int mouseX, int mouseY) {
        String[] labels = {"Penalidades", "Registro"};
        for (int i = 0; i < 2; i++) {
            int x = ribbonX(i);
            boolean active = this.tab.ordinal() == i;
            boolean hover = isOverRibbon(i, mouseX, mouseY);
            int up = active ? RIBBON_UP : hover ? RIBBON_UP - 2 : RIBBON_UP - 4;
            int y = top - COVER - up;
            graphics.fill(x - 1, y - 1, x + RIBBON_W + 1, top + 4, COVER_EDGE);
            graphics.fillGradient(x, y, x + RIBBON_W, top + 4, RIBBON_COLORS[i], RIBBON_COLORS[i] & 0xFFA0A0A0);
            graphics.drawString(this.font, labels[i], x + (RIBBON_W - this.font.width(labels[i])) / 2, y + 2,
                    active ? 0xFFFFF4E0 : 0xFFD8C8B0, false);
        }
    }

    private int ribbonX(int index) {
        return rightPage() + 14 + index * (RIBBON_W + 6);
    }

    private boolean isOverRibbon(int index, double mouseX, double mouseY) {
        int x = ribbonX(index);
        int top = top();
        return mouseX >= x && mouseX < x + RIBBON_W && mouseY >= top - COVER - RIBBON_UP && mouseY < top - COVER;
    }

    private void drawPenalties(GuiGraphics graphics, int pageX, int top) {
        int x = pageX + MARGIN;
        int mode = mode();
        int cycle = cycle();
        boolean open = Ledger.isOpen(mode, cycle);
        int stage = Ledger.stage(mode, cycle);
        header(graphics, pageX, top, "Penalidades");
        int y = top + FIRST_LINE;
        for (int i = 0; i < Ledger.MAX_STAGE; i++) {
            boolean reached = stage > i;
            boolean next = open && stage == i;
            int color = reached ? 0xFF000000 | RED_INK : next ? INK : FADED;
            if (reached) {
                graphics.drawString(this.font, "✖", x - 12, y, color, false);
            } else if (next) {
                graphics.drawString(this.font, "➜", x - 12, y, color, false);
            }
            Component text = Component.literal("+" + Ledger.STAGE_TICKS[i] / 1200 + " min: ").withStyle(ChatFormatting.BOLD)
                    .append(Component.literal(Ledger.STAGE_TEXTS[i]).withStyle(style -> style.withBold(false)));
            y = write(graphics, text, x, y, TEXT_W, color);
        }
        y += LINE;
        if (mode >= Ledger.NEUTRAL) {
            y = write(graphics, Component.literal("Procurado: ").withStyle(ChatFormatting.BOLD)
                    .append(Component.literal("o Foco causa +40% e você brilha 10s a cada 5 min")
                            .withStyle(style -> style.withBold(false))), x, y, TEXT_W, 0xFF000000 | RED_INK);
        }
        write(graphics, Component.literal("Pagar tira todas as penalidades."), x, top + PAGE_H - 8 - LINE, TEXT_W, FADED);
    }

    private void drawRecord(GuiGraphics graphics, int pageX, int top) {
        int x = pageX + MARGIN;
        boolean open = Ledger.isOpen(mode(), cycle());
        header(graphics, pageX, top, "Registro");
        int y = top + FIRST_LINE;
        graphics.drawString(this.font, "Último pagamento:", x, y, INK_SOFT, false);
        y += LINE;
        if (this.state.signer().isEmpty()) {
            graphics.drawString(this.font, "por você mesmo", x + 6, y, FADED, false);
            y += LINE;
        } else {
            graphics.drawString(this.font, Component.literal(this.state.signer()).withStyle(ChatFormatting.BOLD),
                    x + 6, y, INK, false);
            y += LINE;
            if (!open) {
                y = write(graphics, Component.literal("Resiliência em 30s perto dele"), x + 6, y, TEXT_W - 6,
                        0xFF000000 | GREEN_INK);
            }
        }
        y += LINE / 2;
        graphics.drawString(this.font, "Vidas cobradas:", x, y, INK_SOFT, false);
        y += LINE;
        int elapsed = elapsed();
        int shown = 0;
        int hidden = 0;
        for (LedgerMenuPayload.Life life : this.state.lives()) {
            int left = life.ticksLeft() - elapsed;
            if (left <= 0) {
                continue;
            }
            if (shown >= 6) {
                hidden++;
                continue;
            }
            String minutes = (left + 1199) / 1200 + " min";
            graphics.drawString(this.font, this.font.plainSubstrByWidth(life.name(), TEXT_W - 40), x + 6, y,
                    0xFF000000 | RED_INK, false);
            graphics.drawString(this.font, minutes, x + TEXT_W - this.font.width(minutes), y, INK_SOFT, false);
            y += LINE;
            shown++;
        }
        if (shown == 0) {
            graphics.drawString(this.font, "nenhuma", x + 6, y, FADED, false);
        } else if (hidden > 0) {
            graphics.drawString(this.font, "+" + hidden, x + 6, y, INK_SOFT, false);
        }
        write(graphics, Component.literal("Um aliado paga agachado, com clique direito em você segurando esmeraldas."),
                x, top + PAGE_H - 8 - 3 * LINE, TEXT_W, FADED);
    }

    private int closeX() {
        return rightPage() + PAGE_W - 15;
    }

    private boolean isOverClose(double mouseX, double mouseY) {
        int x = closeX();
        int y = top() + 6;
        return mouseX >= x - 2 && mouseX < x + 9 && mouseY >= y - 2 && mouseY < y + 10;
    }

    private void drawClose(GuiGraphics graphics, int top, int mouseX, int mouseY) {
        graphics.drawString(this.font, "✕", closeX(), top + 7,
                isOverClose(mouseX, mouseY) ? 0xFF000000 | RED_INK : INK_SOFT, false);
    }

    // ===== Cliques =====

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0 || this.ticks < OPEN_TICKS) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        if (isOverClose(mouseX, mouseY)) {
            click();
            onClose();
            return true;
        }
        for (int i = 0; i < 2; i++) {
            if (isOverRibbon(i, mouseX, mouseY)) {
                if (this.tab.ordinal() != i) {
                    this.tab = Tab.values()[i];
                    Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0f));
                }
                return true;
            }
        }
        int mode = mode();
        if (isOverButton(mouseX, mouseY) && canPay(Ledger.isOpen(mode, cycle()), Ledger.EMERALDS[mode], emeraldsHeld())) {
            click();
            this.waiting = true;
            PacketDistributor.sendToServer(LedgerPayPayload.INSTANCE);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private static void click() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
    }
}
