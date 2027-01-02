package com.drigohhh.megusmporigins.inkling.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.inkling.InkBody;
import com.drigohhh.megusmporigins.inkling.InkFusion;
import com.drigohhh.megusmporigins.inkling.Inkling;
import com.drigohhh.megusmporigins.registry.inkling.InklingRegistry;
import com.drigohhh.megusmporigins.tecelao.client.CloneDummyPlayer;
import com.drigohhh.megusmporigins.tecelao.client.IllusionCloneRenderer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

// Os Inklings, lado do cliente: o que não é tela nem tinta no chão.
// - os desenhos das entidades (a onda, os clones, os bichos e a bola de tinta) e os Brincos de Tinta em quem está fundido;
// - quem está dentro da sombra de um Inkling não é desenhado para ninguém (nem o nome), e não vê a própria mão;
// - quem está fundido pinga tinta;
// - as bolsas de tinta dizem, só para o Inkling, quanto enchem;
// - a mira do jogo some enquanto o menu do Escurecer está aberto.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class InkClient {
    private static final float DRIP_CHANCE = 0.3f;

    private InkClient() {}

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(InklingRegistry.INK_WAVE.get(), InkWaveRenderer::new);
        event.registerEntityRenderer(InklingRegistry.INK_SOLDIER.get(), IllusionCloneRenderer::new);
        event.registerEntityRenderer(InklingRegistry.INK_SNOWMAN.get(), InkMobRenderer::snowman);
        event.registerEntityRenderer(InklingRegistry.INK_GHAST.get(), InkMobRenderer::ghast);
        event.registerEntityRenderer(InklingRegistry.INK_DRAGON.get(), InkDragonRenderer::new);
        event.registerEntityRenderer(InklingRegistry.INK_BALL.get(), InkBallRenderer::new);
    }

    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            EntityRenderer<? extends Player> renderer = event.getSkin(skin);
            if (renderer instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new InkEarringsLayer(playerRenderer));
            }
        }
    }

    // ===== A Fusão à Tinta =====

    // HIGH: quem está escondido some antes de qualquer outro desenho
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (InkFusion.isInside(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onNameTag(RenderNameTagEvent event) {
        if (event.getEntity() instanceof CloneDummyPlayer dummy && dummy.isInk()
                || event.getEntity() instanceof Player player && InkFusion.isInside(player)) {
            event.setCanRender(TriState.FALSE);
        }
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me != null && InkFusion.isInside(me)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.isPaused()) {
            return;
        }
        for (AbstractClientPlayer player : minecraft.level.players()) {
            RandomSource random = player.getRandom();
            if (!InkFusion.isHost(player) || random.nextFloat() >= DRIP_CHANCE) {
                continue;
            }
            minecraft.level.addParticle(ParticleTypes.SQUID_INK,
                    player.getX() + (random.nextDouble() - 0.5) * player.getBbWidth() * 1.4,
                    player.getY() + random.nextDouble() * player.getBbHeight() * 0.7,
                    player.getZ() + (random.nextDouble() - 0.5) * player.getBbWidth() * 1.4, 0.0, -0.02, 0.0);
        }
    }

    // ===== O resto =====

    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        FoodProperties food = InkBody.ink(event.getItemStack());
        if (food != null && event.getEntity() != null && Inkling.isInkling(event.getEntity())) {
            event.getToolTip().add(Component.translatable("tooltip.megusmp_origins.ink_sac", food.nutrition())
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
        }
    }

    @SubscribeEvent
    public static void onCrosshair(RenderGuiLayerEvent.Pre event) {
        if (event.getName().equals(VanillaGuiLayers.CROSSHAIR) && Minecraft.getInstance().screen instanceof InkWheelScreen) {
            event.setCanceled(true);
        }
    }
}
