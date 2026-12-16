package com.drigohhh.megusmporigins.tecelao.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.tecelao.IllusionCloneEntity;
import com.drigohhh.megusmporigins.network.CloneStrikePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

// Avisa o servidor a cada aperto do M1 (a tecla de atacar, no ar ou não) enquanto o jogador tem uma duplicata da
// Projeção de Duplicatas por perto, para ela golpear junto. Segurar o botão conta como um aperto só.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class CloneStrikeInput {
    private static boolean attackHeld;

    private CloneStrikeInput() {}

    @SubscribeEvent
    public static void onKey(InputEvent.Key event) {
        sync();
    }

    @SubscribeEvent
    public static void onMouseButton(InputEvent.MouseButton.Post event) {
        sync();
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        sync();
    }

    private static void sync() {
        Minecraft minecraft = Minecraft.getInstance();
        boolean held = minecraft.player != null && minecraft.screen == null && !minecraft.player.isSpectator()
                && minecraft.options.keyAttack.isDown();
        if (held && !attackHeld && minecraft.getConnection() != null && hasOwnClone(minecraft)) {
            PacketDistributor.sendToServer(CloneStrikePayload.INSTANCE);
        }
        attackHeld = held;
    }

    private static boolean hasOwnClone(Minecraft minecraft) {
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (entity instanceof IllusionCloneEntity clone && minecraft.player.getUUID().equals(clone.getOwnerUUID())) {
                return true;
            }
        }
        return false;
    }
}
