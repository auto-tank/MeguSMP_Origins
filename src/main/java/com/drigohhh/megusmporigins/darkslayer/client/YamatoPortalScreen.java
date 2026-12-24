package com.drigohhh.megusmporigins.darkslayer.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.abysswalker.TheHollow;
import com.drigohhh.megusmporigins.darkslayer.YamatoPortal;
import com.drigohhh.megusmporigins.network.YamatoPortalChoicePayload;
import com.drigohhh.megusmporigins.network.YamatoPortalCoordsPayload;
import com.drigohhh.megusmporigins.network.YamatoPortalPlayerPayload;
import com.drigohhh.megusmporigins.phantomfantasia.Psychosis;
import com.mojang.authlib.GameProfile;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;

// A escolha de dimensão do Portal da Yamato (aberta pelo YamatoPortalMenuPayload): um botão por dimensão, com o ícone
// dela, em páginas quando são muitas. As abas trocam a lista pela dos jogadores online (com o rosto de cada um) ou pelos
// campos X, Y e Z de uma coordenada da dimensão atual. Escolher manda o destino ao servidor (que começa a canalizar); Esc ou
// Cancelar fecham sem gastar nada.
public class YamatoPortalScreen extends Screen {
    private static final int BUTTON_WIDTH = 220;
    private static final int BUTTON_HEIGHT = 20;
    private static final int GAP = 4;
    private static final int PER_PAGE = 5;
    private static final String[] AXES = {"X", "Y", "Z"};
    private static final int TITLE_COLOR = 0x7FDBFF;
    private static final int SUBTITLE_COLOR = 0xA9B7C9;

    private static final int FIELD_WIDTH = 70;
    // O limite do mundo do vanilla
    private static final int MAX_HORIZONTAL = 30_000_000;

    private enum Tab { DIMENSIONS, PLAYERS, COORDS }

    private final List<ResourceLocation> dimensions;
    private List<PlayerInfo> players = List.of();
    private Tab tab = Tab.DIMENSIONS;
    private int page;
    // X, Y e Z como estão escritos (começam onde o jogador está)
    private final String[] coords = {"", "", ""};
    @Nullable
    private Button openButton;

    private YamatoPortalScreen(List<ResourceLocation> dimensions) {
        super(Component.translatable("screen.megusmp_origins.yamato_portal.title"));
        this.dimensions = dimensions;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            BlockPos pos = player.blockPosition();
            this.coords[0] = Integer.toString(pos.getX());
            this.coords[1] = Integer.toString(pos.getY());
            this.coords[2] = Integer.toString(pos.getZ());
        }
    }

    public static void open(List<ResourceLocation> dimensions) {
        Minecraft.getInstance().setScreen(new YamatoPortalScreen(dimensions));
    }

    // Quantos itens tem a lista da aba aberta
    private int entries() {
        return switch (this.tab) {
            case DIMENSIONS -> this.dimensions.size();
            case PLAYERS -> this.players.size();
            case COORDS -> 0;
        };
    }

    private int pages() {
        return Math.max(1, (entries() + PER_PAGE - 1) / PER_PAGE);
    }

    private int listTop() {
        return this.height / 2 - 68;
    }

    @Override
    protected void init() {
        int x = this.width / 2 - BUTTON_WIDTH / 2;
        int y = listTop();
        int from = this.page * PER_PAGE;
        int to = Math.min(entries(), from + PER_PAGE);
        for (int i = from; i < to; i++) {
            Button.Builder entry;
            if (this.tab == Tab.DIMENSIONS) {
                ResourceLocation dimension = this.dimensions.get(i);
                entry = Button.builder(label(dimension), button -> choose(new YamatoPortalChoicePayload(dimension)));
            } else {
                GameProfile profile = this.players.get(i).getProfile();
                entry = Button.builder(Component.literal(profile.getName()),
                        button -> choose(new YamatoPortalPlayerPayload(profile.getId())));
            }
            addRenderableWidget(entry.bounds(x, y, BUTTON_WIDTH, BUTTON_HEIGHT).build());
            y += BUTTON_HEIGHT + GAP;
        }
        this.openButton = null;
        if (this.tab == Tab.COORDS) {
            initCoords(x);
        }
        int tabs = listTop() + PER_PAGE * (BUTTON_HEIGHT + GAP) + 4;
        addTab(Tab.DIMENSIONS, "tab_dimensions", x, tabs);
        addTab(Tab.PLAYERS, "tab_players", x + 75, tabs);
        addTab(Tab.COORDS, "tab_coords", x + 150, tabs);
        int bottom = bottom();
        if (pages() > 1) {
            addRenderableWidget(Button.builder(Component.literal("<"), button -> turn(-1))
                    .bounds(x, bottom, 20, BUTTON_HEIGHT).build()).active = this.page > 0;
            addRenderableWidget(Button.builder(Component.literal(">"), button -> turn(1))
                    .bounds(x + BUTTON_WIDTH - 20, bottom, 20, BUTTON_HEIGHT).build()).active = this.page < pages() - 1;
        }
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), button -> onClose())
                .bounds(this.width / 2 - 50, bottom, 100, BUTTON_HEIGHT)
                .build());
    }

    private int bottom() {
        return listTop() + (PER_PAGE + 1) * (BUTTON_HEIGHT + GAP) + 4;
    }

    private void addTab(Tab target, String key, int x, int y) {
        addRenderableWidget(Button.builder(Component.translatable("screen.megusmp_origins.yamato_portal." + key),
                button -> show(target)).bounds(x, y, 70, BUTTON_HEIGHT).build()).active = this.tab != target;
    }

    private void show(Tab target) {
        this.tab = target;
        this.page = 0;
        if (target == Tab.PLAYERS) {
            this.players = onlinePlayers();
        }
        rebuildWidgets();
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

    private void initCoords(int x) {
        int y = listTop() + 30;
        for (int i = 0; i < 3; i++) {
            int index = i;
            EditBox field = new EditBox(this.font, x + i * (FIELD_WIDTH + 5), y, FIELD_WIDTH, BUTTON_HEIGHT,
                    Component.literal(AXES[i]));
            field.setMaxLength(9);
            field.setFilter(text -> text.matches("-?\\d*"));
            field.setValue(this.coords[i]);
            field.setResponder(text -> {
                this.coords[index] = text;
                if (this.openButton != null) {
                    this.openButton.active = typedPos() != null;
                }
            });
            addRenderableWidget(field);
        }
        this.openButton = addRenderableWidget(Button.builder(
                Component.translatable("screen.megusmp_origins.yamato_portal.open"), button -> chooseCoords())
                .bounds(this.width / 2 - 60, y + BUTTON_HEIGHT + 12, 120, BUTTON_HEIGHT).build());
        this.openButton.active = typedPos() != null;
    }

    // A coordenada escrita, ou null se falta algum número ou ela fica fora do mundo
    @Nullable
    private BlockPos typedPos() {
        if (Minecraft.getInstance().level == null) {
            return null;
        }
        try {
            BlockPos pos = new BlockPos(Integer.parseInt(this.coords[0]), Integer.parseInt(this.coords[1]),
                    Integer.parseInt(this.coords[2]));
            return Math.abs(pos.getX()) > MAX_HORIZONTAL || Math.abs(pos.getZ()) > MAX_HORIZONTAL
                    || Minecraft.getInstance().level.isOutsideBuildHeight(pos) ? null : pos;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void chooseCoords() {
        BlockPos pos = typedPos();
        if (pos != null) {
            choose(new YamatoPortalCoordsPayload(pos));
        }
    }

    // Enter num dos campos também abre o portal
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && getFocused() instanceof EditBox) {
            chooseCoords();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void turn(int delta) {
        this.page = Math.max(0, Math.min(pages() - 1, this.page + delta));
        rebuildWidgets();
    }

    // O nome da dimensão (traduzido, ou feito do ID) e, nas dos mods, o mod entre parênteses
    private static Component label(ResourceLocation dimension) {
        MutableComponent name = YamatoPortal.dimensionName(dimension).copy();
        String namespace = dimension.getNamespace();
        if (!namespace.equals(ResourceLocation.DEFAULT_NAMESPACE) && !namespace.equals(MeguSMPOrigins.MODID)) {
            name.append(Component.literal(" (" + dimension.getNamespace() + ")").withStyle(ChatFormatting.GRAY));
        }
        return name;
    }

    private static ItemStack icon(ResourceLocation dimension) {
        if (dimension.equals(Level.OVERWORLD.location())) {
            return new ItemStack(Items.GRASS_BLOCK);
        }
        if (dimension.equals(Level.NETHER.location())) {
            return new ItemStack(Items.NETHERRACK);
        }
        if (dimension.equals(Level.END.location())) {
            return new ItemStack(Items.END_STONE);
        }
        if (dimension.equals(Psychosis.LEVEL.location())) {
            return new ItemStack(Items.YELLOW_WOOL);
        }
        if (dimension.equals(YamatoPortal.SEAM)) {
            return new ItemStack(Items.SAND);
        }
        if (dimension.equals(TheHollow.LEVEL.location())) {
            return new ItemStack(Items.CRYING_OBSIDIAN);
        }
        return new ItemStack(Items.ENDER_EYE);
    }

    private void choose(CustomPacketPayload choice) {
        PacketDistributor.sendToServer(choice);
        onClose();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int top = listTop();
        graphics.drawCenteredString(this.font, this.title.copy().withStyle(ChatFormatting.BOLD), this.width / 2, top - 30,
                TITLE_COLOR);
        graphics.drawCenteredString(this.font, subtitle(), this.width / 2, top - 17, SUBTITLE_COLOR);
        if (this.tab == Tab.COORDS) {
            for (int i = 0; i < 3; i++) {
                graphics.drawCenteredString(this.font, AXES[i],
                        this.width / 2 - BUTTON_WIDTH / 2 + i * (FIELD_WIDTH + 5) + FIELD_WIDTH / 2, top + 18, TITLE_COLOR);
            }
        } else if (this.tab == Tab.PLAYERS && this.players.isEmpty()) {
            graphics.drawCenteredString(this.font, Component.translatable("screen.megusmp_origins.yamato_portal.no_players"),
                    this.width / 2, top + 50, SUBTITLE_COLOR);
        }
        int x = this.width / 2 - BUTTON_WIDTH / 2 - 22;
        int y = top + 2;
        int from = this.page * PER_PAGE;
        int to = Math.min(entries(), from + PER_PAGE);
        for (int i = from; i < to; i++) {
            if (this.tab == Tab.DIMENSIONS) {
                graphics.renderItem(icon(this.dimensions.get(i)), x, y);
            } else {
                PlayerFaceRenderer.draw(graphics, this.players.get(i).getSkin(), x, y, 16);
            }
            y += BUTTON_HEIGHT + GAP;
        }
        if (pages() > 1) {
            graphics.drawCenteredString(this.font, (this.page + 1) + "/" + pages(), this.width / 2 - 70, bottom() + 6,
                    SUBTITLE_COLOR);
        }
    }

    private Component subtitle() {
        return switch (this.tab) {
            case DIMENSIONS -> Component.translatable("screen.megusmp_origins.yamato_portal.subtitle");
            case PLAYERS -> Component.translatable("screen.megusmp_origins.yamato_portal.subtitle_players");
            case COORDS -> Component.translatable("screen.megusmp_origins.yamato_portal.subtitle_coords",
                    Minecraft.getInstance().level == null ? ""
                            : YamatoPortal.dimensionName(Minecraft.getInstance().level.dimension().location()));
        };
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
