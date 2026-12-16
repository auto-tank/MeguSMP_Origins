package com.drigohhh.megusmporigins.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

// Os relógios de skill (ver SkillClocks), logo acima da barra de fome, como o do Além do Limite do Fragmentado: um anel
// cheio ao meio-dia que vai se esvaziando no sentido do relógio, com o ícone da skill no meio. Cada fase tem uma cor:
// a skill ligada em laranja, o preço (debuffs) em vermelho-escuro e a recarga em cinza.
// Um relógio sozinho fica centralizado na fome; com mais de um, eles se espalham lado a lado na ordem das skills (a
// skill 1 à esquerda, a 2 à direita).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class SkillClockHud {
    private static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "skill_clocks");
    // O ícone (16px) fica com ~11px, dentro do anel
    private static final float ICON_SCALE = 0.7f;
    private static final float OUTER_RADIUS = 10.5f;
    private static final float INNER_RADIUS = 7.5f;
    private static final float BORDER = 1f;
    // Distância entre os centros de dois relógios vizinhos (o anel com a borda tem 23px)
    private static final float SPACING = 26f;
    private static final int HUNGER_WIDTH = 81;
    private static final int ICON_HEIGHT = 9;
    private static final int ROW_HEIGHT = 25;
    private static final int BORDER_COLOR = 0xFF000000;
    private static final int EMPTY_COLOR = 0xFF1C1414;
    private static final int ACTIVE_COLOR = 0xFFFF7A1A;
    private static final int PRICE_COLOR = 0xFF9C1F2E;
    private static final int COOLDOWN_COLOR = 0xFFB8C4CC;

    private record Shown(SkillClock clock, float remaining, int color) {}

    private SkillClockHud() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().getConnection() == null) {
            SkillClocks.resetClient();
        }
    }

    // Logo depois da fome: ela já subiu o rightHeight, então os relógios ficam acima dela (e as bolhas de ar, acima deles)
    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.FOOD_LEVEL, LAYER, SkillClockHud::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        // Mesmas condições da fome vanilla: some no criativo, no espectador, com F1 e montado num animal com vida
        if (me == null || minecraft.level == null || minecraft.options.hideGui || minecraft.gameMode == null
                || !minecraft.gameMode.canHurtPlayer() || SkillClocks.clientClocks().isEmpty()
                || (me.getVehicle() instanceof LivingEntity vehicle && vehicle.showVehicleHealth())) {
            return;
        }
        long gameTime = minecraft.level.getGameTime();
        float partialTick = deltaTracker.getGameTimeDeltaPartialTick(false);
        List<Shown> shown = new ArrayList<>();
        for (Map.Entry<SkillClock, SkillClocks.State> entry : SkillClocks.clientClocks().entrySet()) {
            float remaining = entry.getValue().remaining(gameTime, partialTick);
            int color = switch (entry.getValue().phase()) {
                case SkillClocks.ACTIVE -> ACTIVE_COLOR;
                case SkillClocks.PRICE -> PRICE_COLOR;
                case SkillClocks.COOLDOWN -> COOLDOWN_COLOR;
                default -> 0;
            };
            if (remaining > 0 && color != 0) {
                shown.add(new Shown(entry.getKey(), remaining, color));
            }
        }
        if (shown.isEmpty()) {
            return;
        }
        shown.sort(Comparator.comparingInt((Shown s) -> s.clock().skill).thenComparingInt(s -> s.clock().ordinal()));

        float middleX = graphics.guiWidth() / 2f + 91 - HUNGER_WIDTH / 2f;
        // A base dos relógios fica na base da fileira de ícones
        float centerY = graphics.guiHeight() - minecraft.gui.rightHeight + ICON_HEIGHT - OUTER_RADIUS - BORDER;
        float[] centersX = new float[shown.size()];
        for (int i = 0; i < shown.size(); i++) {
            centersX[i] = middleX + (i - (shown.size() - 1) / 2f) * SPACING;
        }

        Matrix4f matrix = graphics.pose().last().pose();
        VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.gui());
        for (int i = 0; i < shown.size(); i++) {
            Shown clock = shown.get(i);
            float x = centersX[i];
            HudRing.ring(buffer, matrix, x, centerY, INNER_RADIUS - BORDER, OUTER_RADIUS + BORDER, 0, 1, BORDER_COLOR);
            HudRing.ring(buffer, matrix, x, centerY, INNER_RADIUS, OUTER_RADIUS, 0, 1, EMPTY_COLOR);
            // O que já passou vai do meio-dia até o ponteiro; o que falta, do ponteiro até voltar ao meio-dia
            HudRing.ring(buffer, matrix, x, centerY, INNER_RADIUS, OUTER_RADIUS, 1 - clock.remaining(), 1, clock.color());
        }
        graphics.flush();

        for (int i = 0; i < shown.size(); i++) {
            graphics.pose().pushPose();
            graphics.pose().translate(centersX[i], centerY, 0.0f);
            graphics.pose().scale(ICON_SCALE, ICON_SCALE, 1.0f);
            graphics.renderItem(new ItemStack(shown.get(i).clock().icon), -8, -8);
            graphics.pose().popPose();
        }
        minecraft.gui.rightHeight += ROW_HEIGHT;
    }
}
