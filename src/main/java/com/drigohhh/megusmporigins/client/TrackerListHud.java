package com.drigohhh.megusmporigins.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.network.TrackerListPayload;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import java.util.Map;
import java.util.TreeMap;

// As listas de jogadores no canto de cima da tela (TrackerListPayload): cada linha é "nome · estado · distância seta",
// na cor do estado, com a seta apontando para onde ele está em relação ao olhar; o rodapé de cada lista vai em cinza.
// Foi a lista do Parasitismo (Aversão e Zelo Evoluído) e hoje serve também à Tocha Escura.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class TrackerListHud {
    private static final ResourceLocation LAYER = MeguSMPOrigins.id("tracker_list");
    private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
    private static final int FOOTER_COLOR = 0xFF9A9A9A;
    private static final int LINE_HEIGHT = 10;
    private static final int LIST_GAP = 4;

    private static final Map<Byte, TrackerListPayload> LISTS = new TreeMap<>();

    private TrackerListHud() {}

    public static void set(TrackerListPayload payload) {
        if (payload.isEmpty()) {
            LISTS.remove(payload.list());
        } else {
            LISTS.put(payload.list(), payload);
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().getConnection() == null) {
            LISTS.clear();
        }
    }

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.BOSS_OVERLAY, LAYER, TrackerListHud::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null || minecraft.options.hideGui || LISTS.isEmpty()) {
            return;
        }
        int x = 4;
        int y = 4;
        for (TrackerListPayload list : LISTS.values()) {
            for (TrackerListPayload.Entry entry : list.entries()) {
                String where;
                if (entry.distance() < 0) {
                    where = "outra dimensão";
                } else {
                    float relative = Mth.wrapDegrees(entry.yaw() - me.getYRot());
                    int index = Math.floorMod(Math.round(relative / 45.0f), ARROWS.length);
                    where = entry.distance() + "m " + ARROWS[index];
                }
                graphics.drawString(minecraft.font, entry.name() + " · " + entry.label() + " · " + where, x, y,
                        entry.color(), true);
                y += LINE_HEIGHT;
            }
            if (!list.footer().isEmpty()) {
                graphics.drawString(minecraft.font, list.footer(), x, y, FOOTER_COLOR, true);
                y += LINE_HEIGHT;
            }
            y += LIST_GAP;
        }
    }
}
