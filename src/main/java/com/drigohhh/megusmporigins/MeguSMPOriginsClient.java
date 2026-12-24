package com.drigohhh.megusmporigins;

import com.drigohhh.megusmporigins.client.DroppedItemRenderer;
import com.drigohhh.megusmporigins.elderdragon.client.ThrownIgnidracoRenderer;
import com.drigohhh.megusmporigins.entity.monarca.PossessionSpellEntity;
import com.drigohhh.megusmporigins.monarca.PossessionHud;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.registry.abysswalker.AbysswalkerRegistry;
import com.drigohhh.megusmporigins.registry.aversaozelo.AversaoZeloRegistry;
import com.drigohhh.megusmporigins.registry.elderdragon.ElderDragonRegistry;
import com.drigohhh.megusmporigins.pinoquio.client.DroppedHeartRenderer;
import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import com.drigohhh.megusmporigins.registry.particula.ParticulaRegistry;
import com.drigohhh.megusmporigins.registry.phantomfantasia.PhantomFantasiaRegistry;
import com.drigohhh.megusmporigins.registry.pinoquio.PinoquioRegistry;
import com.drigohhh.megusmporigins.registry.tecelao.TecelaoRegistry;
import com.drigohhh.megusmporigins.registry.tests.TestEntities;
import com.drigohhh.megusmporigins.registry.weaponmaster.WeaponMasterRegistry;
import com.drigohhh.megusmporigins.tecelao.client.IllusionCloneRenderer;
import com.drigohhh.megusmporigins.weaponmaster.client.ThrownWeaponRenderer;
import com.drigohhh.megusmporigins.util.SafeSlots;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.Slot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ContainerScreenEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Arrays;
import java.util.List;

@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public class MeguSMPOriginsClient {
    // Teclas de habilidade do NeoOrigins, achadas pelo nome (sem depender do código dele)
    private static List<KeyMapping> skillKeys;
    private static boolean skillKeyHeld;

    private static final int HUD_BAR_WIDTH = 60;
    private static final int HUD_BAR_HEIGHT = 3;

    @SubscribeEvent
    public static void registerEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(TestEntities.BLOOD_CIRCLE.get(), NoopRenderer::new);
        event.registerEntityRenderer(TestEntities.BLOOD_SPHERE.get(), NoopRenderer::new);
        event.registerEntityRenderer(TestEntities.PLASMA_BITE.get(), NoopRenderer::new);
        event.registerEntityRenderer(MonarcaRegistry.POSSESSION_SPELL.get(), NoopRenderer::new);
        event.registerEntityRenderer(MonarcaRegistry.DROPPED_ORB.get(), DroppedItemRenderer::new);
        event.registerEntityRenderer(AbysswalkerRegistry.RIFT_PORTAL.get(), NoopRenderer::new);
        event.registerEntityRenderer(TecelaoRegistry.ILLUSION_CLONE.get(), IllusionCloneRenderer::new);
        // A estátua do Pinóquio usa o mesmo desenho da duplicata do Tecelão (o próprio dono)
        event.registerEntityRenderer(PinoquioRegistry.STATUE.get(), IllusionCloneRenderer::new);
        event.registerEntityRenderer(PinoquioRegistry.DROPPED_HEART.get(), DroppedHeartRenderer::new);
        // O corpo de quem está na psicose do Mindless Dungeon também
        event.registerEntityRenderer(PhantomFantasiaRegistry.PSYCHOSIS_BODY.get(), IllusionCloneRenderer::new);
        // E os corpos da Repatriação da Partícula de Deus (o do mundo, como um fantasma, e a réplica na praia)
        event.registerEntityRenderer(ParticulaRegistry.REPATRIATION_BODY.get(), IllusionCloneRenderer::new);
        event.registerEntityRenderer(WeaponMasterRegistry.THROWN_WEAPON.get(), ThrownWeaponRenderer::new);
        event.registerEntityRenderer(ElderDragonRegistry.THROWN_IGNIDRACO.get(), ThrownIgnidracoRenderer::new);
        // As correntes da Aversão e Zelo são desenhadas pelo AversionZealClient (do braço do dono até a ponta)
        event.registerEntityRenderer(AversaoZeloRegistry.CHAIN.get(), NoopRenderer::new);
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
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getConnection() == null || minecraft.level == null) {
            PossessionHud.reset();
        } else {
            PossessionHud.tick(minecraft.level.getGameTime());
        }
    }

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR,
                ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "possession_hud"), MeguSMPOriginsClient::renderPossessionHud);
    }

    // Contorno branco nos orbes da Utopia Assombrada cujas bestas estão em campo (a marca vem do servidor no item)
    @SubscribeEvent
    public static void onContainerForeground(ContainerScreenEvent.Render.Foreground event) {
        GuiGraphics graphics = event.getGuiGraphics();
        for (Slot slot : event.getContainerScreen().getMenu().slots) {
            if (slot.isActive() && SafeSlots.item(slot).has(MonarcaRegistry.IN_FIELD.get())) {
                graphics.pose().pushPose();
                graphics.pose().translate(0, 0, 300);
                graphics.renderOutline(slot.x - 1, slot.y - 1, 18, 18, 0xFFFFFFFF);
                graphics.pose().popPose();
            }
        }
    }

    // Barra logo abaixo da mira: enche durante a canalização da Posse do Absurdo (com o dano atual)
    // e esvazia durante a recarga (com os segundos que faltam)
    private static void renderPossessionHud(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        byte mode = PossessionHud.mode();
        if (mode == PossessionHud.NONE || minecraft.options.hideGui || minecraft.level == null) {
            return;
        }

        // Relógio do mundo (sincronizado com o servidor e parado durante o pause), não os ticks do cliente
        long gameTime = minecraft.level.getGameTime();
        float progress = PossessionHud.progress(gameTime, deltaTracker.getGameTimeDeltaPartialTick(false));
        boolean charging = mode == PossessionHud.CHARGING;
        int x = graphics.guiWidth() / 2 - HUD_BAR_WIDTH / 2;
        int y = graphics.guiHeight() / 2 + 12;
        int filled = Math.round(HUD_BAR_WIDTH * (charging ? progress : 1 - progress));

        graphics.fill(x - 1, y - 1, x + HUD_BAR_WIDTH + 1, y + HUD_BAR_HEIGHT + 1, 0xAA000000);
        graphics.fill(x, y, x + filled, y + HUD_BAR_HEIGHT, charging ? 0xFF4FE3E3 : 0xFF7A5C9E);

        String text = charging
                ? String.format("%.1f", PossessionSpellEntity.damageFor(PossessionHud.elapsedTicks(gameTime)))
                : (PossessionHud.remainingTicks(gameTime) + 19) / 20 + "s";
        graphics.drawCenteredString(minecraft.font, text, graphics.guiWidth() / 2, y + HUD_BAR_HEIGHT + 3,
                charging ? 0xFF4FE3E3 : 0xFFB9A6D6);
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
