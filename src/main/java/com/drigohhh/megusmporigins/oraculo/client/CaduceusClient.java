package com.drigohhh.megusmporigins.oraculo.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.client.HudBars;
import com.drigohhh.megusmporigins.item.oraculo.CaduceusPiece;
import com.drigohhh.megusmporigins.oraculo.Execution;
import com.drigohhh.megusmporigins.oraculo.Shin;
import com.drigohhh.megusmporigins.registry.oraculo.OraculoRegistry;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.core.component.DataComponents;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.IClientMobEffectExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

// Caduceus e Execução do Oráculo do Indicador, lado do cliente:
// - o escudo do Caduceus é desenhado como o escudo vanilla (o modelo dele aponta para o do escudo, que é desenhado pelo
//   renderizador de itens especiais: este só repassa um escudo vanilla), e levanta ao bloquear (a propriedade blocking);
// - o Sangramento usa o ícone do Dano Instantâneo vanilla (não tem textura própria);
// - os 5 pontinhos da Execução embaixo da mira, só com uma arma do Caduceus na mão: dourados conforme os stacks, e
//   piscando quando carregados.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class CaduceusClient {
    private static final ResourceLocation STACKS_LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "execution_stacks");
    private static final int DOT_SIZE = 3;
    private static final int DOT_GAP = 2;
    // Abaixo da mira e do indicador de ataque vanilla que fica embaixo dela (o do golpe carregado, de 9 a 13 pixels
    // abaixo do centro), sem encostar nele; também fica abaixo da barra da Insanidade do Third Eye Tango (de 12 a 15)
    private static final int DOTS_BELOW_CENTER = 18;
    private static final int DOT_EMPTY = 0x66FFFFFF;
    private static final int DOT_BORDER = 0xAA000000;
    private static final int DOT_FULL = 0xFFF2C230;
    private static final int DOT_CHARGED = 0xFFFFF3B0;
    // Uma piscada a cada ~0,6s
    private static final float BLINK_SPEED = 0.5f;

    private static ItemStack vanillaShield;

    private CaduceusClient() {}

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ItemProperties.register(OraculoRegistry.CADUCEUS_SHIELD.get(),
                ResourceLocation.withDefaultNamespace("blocking"),
                (stack, level, entity, seed) -> entity != null && entity.isUsingItem() && entity.getUseItem() == stack
                        ? 1.0f : 0.0f));
    }

    @SubscribeEvent
    public static void onRegisterClientExtensions(RegisterClientExtensionsEvent event) {
        event.registerItem(new IClientItemExtensions() {
            private BlockEntityWithoutLevelRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) {
                    Minecraft minecraft = Minecraft.getInstance();
                    renderer = new BlockEntityWithoutLevelRenderer(minecraft.getBlockEntityRenderDispatcher(),
                            minecraft.getEntityModels()) {
                        @Override
                        public void renderByItem(ItemStack stack, ItemDisplayContext displayContext, PoseStack poseStack,
                                                 MultiBufferSource buffer, int packedLight, int packedOverlay) {
                            if (vanillaShield == null) {
                                vanillaShield = new ItemStack(Items.SHIELD);
                            }
                            // O brilho dos encantamentos
                            vanillaShield.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, stack.hasFoil());
                            Minecraft.getInstance().getItemRenderer().getBlockEntityRenderer().renderByItem(vanillaShield,
                                    displayContext, poseStack, buffer, packedLight, packedOverlay);
                        }
                    };
                }
                return renderer;
            }
        }, OraculoRegistry.CADUCEUS_SHIELD.get());

        event.registerMobEffect(new IClientMobEffectExtensions() {
            @Override
            public boolean renderInventoryIcon(MobEffectInstance instance, EffectRenderingInventoryScreen<?> screen,
                                               GuiGraphics guiGraphics, int x, int y, int blitOffset) {
                guiGraphics.blit(x, y + 7, blitOffset, 18, 18, icon());
                return true;
            }

            @Override
            public boolean renderGuiIcon(MobEffectInstance instance, Gui gui, GuiGraphics guiGraphics, int x, int y,
                                         float z, float alpha) {
                guiGraphics.setColor(1.0f, 1.0f, 1.0f, alpha);
                guiGraphics.blit(x + 3, y + 3, (int) z, 18, 18, icon());
                guiGraphics.setColor(1.0f, 1.0f, 1.0f, 1.0f);
                return true;
            }
        }, OraculoRegistry.BLEEDING.get());
    }

    private static TextureAtlasSprite icon() {
        return Minecraft.getInstance().getMobEffectTextures().get(MobEffects.HARM);
    }

    // ===== Os stacks da Execução =====

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, STACKS_LAYER, CaduceusClient::renderStacks);
    }

    private static void renderStacks(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null || minecraft.options.hideGui || !Shin.isOraculo(me)
                || CaduceusPiece.weaponOf(me.getMainHandItem()) == null) {
            return;
        }
        int stacks = Execution.stacks(me);
        int full = DOT_FULL;
        if (Execution.isCharged(me)) {
            float time = me.tickCount + deltaTracker.getGameTimeDeltaPartialTick(true);
            full = HudBars.mix(DOT_FULL, DOT_CHARGED, (Mth.sin(time * BLINK_SPEED) + 1.0f) / 2.0f);
        }
        int width = Execution.MAX_STACKS * DOT_SIZE + (Execution.MAX_STACKS - 1) * DOT_GAP;
        int x = graphics.guiWidth() / 2 - width / 2;
        int y = graphics.guiHeight() / 2 + DOTS_BELOW_CENTER;
        for (int i = 0; i < Execution.MAX_STACKS; i++) {
            int left = x + i * (DOT_SIZE + DOT_GAP);
            graphics.fill(left - 1, y - 1, left + DOT_SIZE + 1, y + DOT_SIZE + 1, DOT_BORDER);
            graphics.fill(left, y, left + DOT_SIZE, y + DOT_SIZE, i < stacks ? full : DOT_EMPTY);
        }
    }
}
