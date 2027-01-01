package com.drigohhh.megusmporigins.abysswalker.client;

import com.drigohhh.megusmporigins.network.AbyssalInvitationPayload;
import com.mojang.authlib.GameProfile;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;

// O menu do Abyssal Invitation (aberto pelo AbyssalInvitationMenuPayload), no molde do Portal da Yamato: os jogadores
// online com o rosto de cada um, em páginas; embaixo, "Ir" e "Chamar"; e o botão que manda o convite, que só acende com
// um jogador e uma das duas opções escolhidos. O que está escolhido fica com uma moldura roxa. Esc ou Cancelar fecham
// sem gastar nada.
public class AbyssalInvitationScreen extends Screen {
    private static final int BUTTON_WIDTH = 220;
    private static final int BUTTON_HEIGHT = 20;
    private static final int GAP = 4;
    private static final int PER_PAGE = 5;
    private static final int HALF_WIDTH = (BUTTON_WIDTH - GAP) / 2;
    private static final int TITLE_COLOR = 0xB98CFF;
    private static final int SUBTITLE_COLOR = 0xA9A3C4;
    private static final int FRAME_COLOR = 0xFFB054FF;
    private static final String KEY = "screen.megusmp_origins.abyssal_invitation.";

    private final List<PlayerInfo> players = onlinePlayers();
    private int page;
    @Nullable
    private GameProfile target;
    // true: chamar; false: ir; null: ainda não escolheu
    @Nullable
    private Boolean call;

    private AbyssalInvitationScreen() {
        super(Component.translatable(KEY + "title"));
    }

    public static void open() {
        Minecraft.getInstance().setScreen(new AbyssalInvitationScreen());
    }

    // Os outros jogadores da lista do Tab, em ordem alfabética, sem os espectadores
    private static List<PlayerInfo> onlinePlayers() {
        LocalPlayer self = Minecraft.getInstance().player;
        if (self == null) {
            return List.of();
        }
        return self.connection.getListedOnlinePlayers().stream()
                .filter(info -> !info.getProfile().getId().equals(self.getUUID()) && info.getGameMode() != GameType.SPECTATOR)
                .sorted(Comparator.comparing(info -> info.getProfile().getName(), String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private int pages() {
        return Math.max(1, (this.players.size() + PER_PAGE - 1) / PER_PAGE);
    }

    private int left() {
        return this.width / 2 - BUTTON_WIDTH / 2;
    }

    private int listTop() {
        return this.height / 2 - 74;
    }

    private int modeTop() {
        return listTop() + PER_PAGE * (BUTTON_HEIGHT + GAP) + 4;
    }

    private int sendTop() {
        return modeTop() + BUTTON_HEIGHT + GAP;
    }

    private int bottom() {
        return sendTop() + BUTTON_HEIGHT + GAP;
    }

    @Override
    protected void init() {
        int x = left();
        int y = listTop();
        int from = this.page * PER_PAGE;
        int to = Math.min(this.players.size(), from + PER_PAGE);
        for (int i = from; i < to; i++) {
            GameProfile profile = this.players.get(i).getProfile();
            MutableComponent name = Component.literal(profile.getName());
            addRenderableWidget(Button.builder(isTarget(profile) ? name.withStyle(ChatFormatting.LIGHT_PURPLE) : name,
                    button -> pick(profile)).bounds(x, y, BUTTON_WIDTH, BUTTON_HEIGHT).build());
            y += BUTTON_HEIGHT + GAP;
        }
        addMode("go", false, x);
        addMode("call", true, x + HALF_WIDTH + GAP);
        addRenderableWidget(Button.builder(Component.translatable(KEY + "send"), button -> send())
                .bounds(x, sendTop(), BUTTON_WIDTH, BUTTON_HEIGHT).build()).active = this.target != null && this.call != null;
        if (pages() > 1) {
            addRenderableWidget(Button.builder(Component.literal("<"), button -> turn(-1))
                    .bounds(x, bottom(), 20, BUTTON_HEIGHT).build()).active = this.page > 0;
            addRenderableWidget(Button.builder(Component.literal(">"), button -> turn(1))
                    .bounds(x + BUTTON_WIDTH - 20, bottom(), 20, BUTTON_HEIGHT).build()).active = this.page < pages() - 1;
        }
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), button -> onClose())
                .bounds(this.width / 2 - 50, bottom(), 100, BUTTON_HEIGHT).build());
    }

    private void addMode(String key, boolean mode, int x) {
        MutableComponent label = Component.translatable(KEY + key);
        boolean chosen = this.call != null && this.call == mode;
        addRenderableWidget(Button.builder(chosen ? label.withStyle(ChatFormatting.LIGHT_PURPLE) : label, button -> {
            this.call = mode;
            rebuildWidgets();
        }).bounds(x, modeTop(), HALF_WIDTH, BUTTON_HEIGHT)
                .tooltip(Tooltip.create(Component.translatable(KEY + key + "_hint"))).build());
    }

    private boolean isTarget(GameProfile profile) {
        return this.target != null && this.target.getId().equals(profile.getId());
    }

    private void pick(GameProfile profile) {
        this.target = profile;
        rebuildWidgets();
    }

    private void turn(int delta) {
        this.page = Math.max(0, Math.min(pages() - 1, this.page + delta));
        rebuildWidgets();
    }

    private void send() {
        if (this.target != null && this.call != null) {
            PacketDistributor.sendToServer(new AbyssalInvitationPayload(this.target.getId(), this.call));
            onClose();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int top = listTop();
        graphics.drawCenteredString(this.font, this.title.copy().withStyle(ChatFormatting.BOLD), this.width / 2, top - 30,
                TITLE_COLOR);
        graphics.drawCenteredString(this.font, subtitle(), this.width / 2, top - 17, SUBTITLE_COLOR);
        if (this.players.isEmpty()) {
            graphics.drawCenteredString(this.font, Component.translatable(KEY + "no_players"), this.width / 2, top + 50,
                    SUBTITLE_COLOR);
        }
        int y = top;
        int from = this.page * PER_PAGE;
        int to = Math.min(this.players.size(), from + PER_PAGE);
        for (int i = from; i < to; i++) {
            PlayerInfo info = this.players.get(i);
            PlayerFaceRenderer.draw(graphics, info.getSkin(), left() - 22, y + 2, 16);
            if (isTarget(info.getProfile())) {
                graphics.renderOutline(left() - 1, y - 1, BUTTON_WIDTH + 2, BUTTON_HEIGHT + 2, FRAME_COLOR);
            }
            y += BUTTON_HEIGHT + GAP;
        }
        if (this.call != null) {
            graphics.renderOutline((this.call ? left() + HALF_WIDTH + GAP : left()) - 1, modeTop() - 1, HALF_WIDTH + 2,
                    BUTTON_HEIGHT + 2, FRAME_COLOR);
        }
        if (pages() > 1) {
            graphics.drawCenteredString(this.font, (this.page + 1) + "/" + pages(), this.width / 2 - 70, bottom() + 6,
                    SUBTITLE_COLOR);
        }
    }

    // O que falta escolher ou, com tudo escolhido, o que o convite vai fazer
    private Component subtitle() {
        if (this.target == null) {
            return Component.translatable(KEY + "pick_player");
        }
        if (this.call == null) {
            return Component.translatable(KEY + "pick_mode", this.target.getName());
        }
        return Component.translatable(KEY + (this.call ? "will_call" : "will_go"), this.target.getName());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
