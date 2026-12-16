package com.drigohhh.megusmporigins.darkslayer.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.abysswalker.TheHollow;
import com.drigohhh.megusmporigins.darkslayer.YamatoPortal;
import com.drigohhh.megusmporigins.network.YamatoPortalChoicePayload;
import com.drigohhh.megusmporigins.phantomfantasia.Psychosis;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

// A escolha de dimensão do Portal da Yamato (aberta pelo YamatoPortalMenuPayload): um botão por dimensão, com o ícone
// dela, em páginas quando são muitas. Escolher manda a dimensão ao servidor (que começa a canalizar); Esc ou Cancelar
// fecham sem gastar nada.
public class YamatoPortalScreen extends Screen {
    private static final int BUTTON_WIDTH = 220;
    private static final int BUTTON_HEIGHT = 20;
    private static final int GAP = 4;
    private static final int PER_PAGE = 6;
    private static final int TITLE_COLOR = 0x7FDBFF;
    private static final int SUBTITLE_COLOR = 0xA9B7C9;

    private final List<ResourceLocation> dimensions;
    private int page;

    private YamatoPortalScreen(List<ResourceLocation> dimensions) {
        super(Component.translatable("screen.megusmp_origins.yamato_portal.title"));
        this.dimensions = dimensions;
    }

    public static void open(List<ResourceLocation> dimensions) {
        Minecraft.getInstance().setScreen(new YamatoPortalScreen(dimensions));
    }

    private int pages() {
        return Math.max(1, (this.dimensions.size() + PER_PAGE - 1) / PER_PAGE);
    }

    private int listTop() {
        int shown = Math.min(PER_PAGE, this.dimensions.size());
        return this.height / 2 - (shown * (BUTTON_HEIGHT + GAP)) / 2 + 4;
    }

    @Override
    protected void init() {
        int x = this.width / 2 - BUTTON_WIDTH / 2;
        int y = listTop();
        int from = this.page * PER_PAGE;
        int to = Math.min(this.dimensions.size(), from + PER_PAGE);
        for (int i = from; i < to; i++) {
            ResourceLocation dimension = this.dimensions.get(i);
            addRenderableWidget(Button.builder(label(dimension), button -> choose(dimension))
                    .bounds(x, y, BUTTON_WIDTH, BUTTON_HEIGHT)
                    .build());
            y += BUTTON_HEIGHT + GAP;
        }
        int bottom = listTop() + PER_PAGE * (BUTTON_HEIGHT + GAP) + 4;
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

    private void choose(ResourceLocation dimension) {
        PacketDistributor.sendToServer(new YamatoPortalChoicePayload(dimension));
        onClose();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int top = listTop();
        graphics.drawCenteredString(this.font, this.title.copy().withStyle(ChatFormatting.BOLD), this.width / 2, top - 30,
                TITLE_COLOR);
        graphics.drawCenteredString(this.font, Component.translatable("screen.megusmp_origins.yamato_portal.subtitle"),
                this.width / 2, top - 17, SUBTITLE_COLOR);
        int x = this.width / 2 - BUTTON_WIDTH / 2 - 22;
        int y = top + 2;
        int from = this.page * PER_PAGE;
        int to = Math.min(this.dimensions.size(), from + PER_PAGE);
        for (int i = from; i < to; i++) {
            graphics.renderItem(icon(this.dimensions.get(i)), x, y);
            y += BUTTON_HEIGHT + GAP;
        }
        if (pages() > 1) {
            int bottom = listTop() + PER_PAGE * (BUTTON_HEIGHT + GAP) + 4;
            graphics.drawCenteredString(this.font, (this.page + 1) + "/" + pages(), this.width / 2 - 75, bottom + 6,
                    SUBTITLE_COLOR);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
