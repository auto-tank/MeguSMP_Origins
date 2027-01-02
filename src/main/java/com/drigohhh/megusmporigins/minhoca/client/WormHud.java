package com.drigohhh.megusmporigins.minhoca.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.client.HudBars;
import com.drigohhh.megusmporigins.entity.minhoca.InfernalWormEntity;
import com.drigohhh.megusmporigins.minhoca.CosmicWorm;
import com.drigohhh.megusmporigins.minhoca.InfernalForm;
import com.drigohhh.megusmporigins.minhoca.WormForm;
import com.drigohhh.megusmporigins.minhoca.WormStage;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import javax.annotation.Nullable;

// As barras da Minhoca Cósmica, em cima da fileira de fome (HudBars):
// - na Cósmica, a partir do nível 10: o ímpeto da corrida, que brilha quando está cheio (CosmicForm);
// - na Infernal: a vida da minhoca pequena e a da média ou, mortas, quanto falta para voltarem (InfernalStatusPayload).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class WormHud {
    private static final ResourceLocation LAYER = MeguSMPOrigins.id("worm_bars");
    private static final int MOMENTUM = 0xFF8E4FE0;
    private static final int MOMENTUM_FULL = 0xFFD9A6FF;
    private static final int SMALL = 0xFFFF9A3D;
    private static final int MEDIUM = 0xFFE0402A;
    private static final int COLD = 0xFF5AA9E6;
    private static final int GONE = 0xFF5A5A5A;
    private static final int SHINE = 0x66FFFFFF;
    private static final int LABEL = 0xFFE8E2F2;
    private static final int LABEL_GONE = 0xFF9A9A9A;

    // gameTime em que cada uma volta; 0 = viva
    private static long smallReturns;
    private static long mediumReturns;
    @Nullable
    private static InfernalWormEntity small;
    @Nullable
    private static InfernalWormEntity medium;

    private WormHud() {}

    public static void setReturns(long small, long medium) {
        smallReturns = small;
        mediumReturns = medium;
    }

    static void forget() {
        smallReturns = 0L;
        mediumReturns = 0L;
        small = null;
        medium = null;
    }

    // Procura as duas minhocas dele por perto, duas vezes por segundo
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null || minecraft.level == null || !CosmicWorm.isForm(me, WormForm.INFERNAL)) {
            small = null;
            medium = null;
            return;
        }
        if (me.tickCount % 10 != 0) {
            return;
        }
        small = null;
        medium = null;
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (entity instanceof InfernalWormEntity worm && worm.isAlive() && me.getUUID().equals(worm.getOwnerUUID())) {
                if (worm.isSmall()) {
                    small = worm;
                } else {
                    medium = worm;
                }
            }
        }
    }

    @SubscribeEvent
    public static void onRegisterLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.FOOD_LEVEL, LAYER, WormHud::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null || minecraft.level == null || minecraft.options.hideGui || !CosmicWorm.isWorm(me)) {
            return;
        }
        switch (CosmicWorm.form(me)) {
            case COSMIC -> {
                if (WormStage.of(me) >= 2) {
                    momentum(graphics, me);
                }
            }
            case INFERNAL -> {
                boolean cold = !InfernalForm.isHot(me.level());
                worm(graphics, me, medium, mediumReturns, "medium", cold ? COLD : MEDIUM);
                worm(graphics, me, small, smallReturns, "small", cold ? COLD : SMALL);
            }
            default -> {
            }
        }
    }

    private static void momentum(GuiGraphics graphics, LocalPlayer me) {
        double power = CosmicWorm.power(me);
        boolean full = power >= 1.0;
        float pulse = full ? 0.5f + 0.5f * Mth.sin(me.tickCount * 0.35f) : 0.0f;
        HudBars.drawAboveFood(graphics, power, HudBars.mix(MOMENTUM, MOMENTUM_FULL, pulse), SHINE,
                Component.translatable("hud.megusmp_origins.worm.momentum").getString(), full ? MOMENTUM_FULL : LABEL, true);
    }

    private static void worm(GuiGraphics graphics, LocalPlayer me, @Nullable InfernalWormEntity worm, long returns, String which,
                             int color) {
        String name = Component.translatable("hud.megusmp_origins.worm." + which).getString();
        if (worm != null && worm.isAlive()) {
            HudBars.drawAboveFood(graphics, worm.getHealth() / worm.getMaxHealth(), color, SHINE,
                    name + " " + Mth.ceil(worm.getHealth()), LABEL, true);
            return;
        }
        long left = Math.max(0L, returns - me.level().getGameTime());
        // Ainda chegando (entrou na forma agora, ou mudou de dimensão): nada para dizer
        if (left == 0L) {
            return;
        }
        long seconds = (left + 19) / 20;
        HudBars.drawAboveFood(graphics, 1.0 - (double) left / InfernalForm.RETURN_TICKS, GONE, 0,
                name + " " + seconds / 60 + ":" + String.format("%02d", seconds % 60), LABEL_GONE, true);
    }
}
