package com.drigohhh.drismp;

import com.drigohhh.drismp.network.SkillKeyPayload;
import com.drigohhh.drismp.registry.monarca.MonarcaRegistry;
import com.drigohhh.drismp.registry.tests.TestEntities;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Arrays;
import java.util.List;

@EventBusSubscriber(modid = DriSMP.MODID, value = Dist.CLIENT)
public class DriSMPClient {
    // Teclas de habilidade do NeoOrigins, achadas pelo nome (sem depender do código dele)
    private static List<KeyMapping> skillKeys;
    private static boolean skillKeyHeld;

    @SubscribeEvent
    public static void registerEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(TestEntities.BLOOD_CIRCLE.get(), NoopRenderer::new);
        event.registerEntityRenderer(TestEntities.BLOOD_SPHERE.get(), NoopRenderer::new);
        event.registerEntityRenderer(TestEntities.PLASMA_BITE.get(), NoopRenderer::new);
        event.registerEntityRenderer(MonarcaRegistry.POSSESSION_SPELL.get(), NoopRenderer::new);
    }

    // Avisa o servidor assim que a tecla muda (ver SkillKeyPayload); o tick cobre telas abertas soltando as teclas
    @SubscribeEvent
    public static void onKey(InputEvent.Key event) {
        syncSkillKeys();
    }

    @SubscribeEvent
    public static void onMouseButton(InputEvent.MouseButton.Post event) {
        syncSkillKeys();
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        syncSkillKeys();
    }

    private static void syncSkillKeys() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getConnection() == null) {
            skillKeyHeld = false;
            return;
        }
        if (skillKeys == null) {
            skillKeys = Arrays.stream(minecraft.options.keyMappings)
                    .filter(key -> isSkillKey(key.getName()))
                    .toList();
        }

        boolean held = skillKeys.stream().anyMatch(KeyMapping::isDown);
        if (held != skillKeyHeld) {
            skillKeyHeld = held;
            PacketDistributor.sendToServer(new SkillKeyPayload(held));
        }
    }

    // Poderes com "key": N no JSON usam as teclas "key.neoorigins.hotkey.N"; as fixas são skill_1..6 e class_skill
    private static boolean isSkillKey(String name) {
        return name.startsWith("key.neoorigins.hotkey.")
                || name.startsWith("key.neoorigins.skill_")
                || name.equals("key.neoorigins.class_skill");
    }
}
