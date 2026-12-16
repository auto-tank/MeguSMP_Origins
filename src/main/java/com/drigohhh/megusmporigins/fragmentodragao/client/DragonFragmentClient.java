package com.drigohhh.megusmporigins.fragmentodragao.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.fragmentodragao.DragonClaws;
import com.drigohhh.megusmporigins.fragmentodragao.DragonFragment;
import com.drigohhh.megusmporigins.fragmentodragao.PurpleBreath;
import com.drigohhh.megusmporigins.network.DragonClawPayload;
import com.drigohhh.megusmporigins.registry.fragmentodragao.FragmentoDragaoRegistry;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.asm.enumextension.EnumProxy;
import net.neoforged.neoforge.client.IArmPoseTransformer;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Quaternionf;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

// Fragmento de Dragão, lado do cliente:
// - as garras (DragonClawsLayer) em quem está com elas para fora, deslizando para fora da mão, e na primeira pessoa, na
//   mão vazia; com alguém seguro, os dois braços esticados para a frente, acompanhando a cabeça (MEGUSMP_ORIGINS_DRAGON_GRIP);
// - com as garras para fora, o clique de usar mirando alguém a até 4 blocos agarra (DragonClawPayload; mirando outra
//   coisa, o clique faz o de sempre). Com alguém seguro, o clique de usar larga e o de ataque arremessa. Segurar o botão
//   não repete;
// - a barra do fôlego do Hálito Púrpura Flamejante embaixo da mira, com o que vai sair se soltar agora;
// - a bola de fogo é uma fire charge roxa (PurpleFireballRenderer) com um rastro de partículas; o agarrão não tem desenho.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class DragonFragmentClient {
    // Os dois braços esticados para a frente, seguindo a cabeça (ver enumextensions.json)
    public static final EnumProxy<HumanoidModel.ArmPose> GRIP_POSE = new EnumProxy<>(
            HumanoidModel.ArmPose.class, false, (IArmPoseTransformer) DragonFragmentClient::poseGripArm);

    // As garras deslizam para fora em 4 ticks e recolhem em 3
    private static final float GROW_STEP = 1.0f / 4.0f;
    private static final float RETRACT_STEP = 1.0f / 3.0f;

    private static final ResourceLocation BREATH_LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "purple_breath");
    private static final int BAR_WIDTH = 60;
    private static final int BAR_HEIGHT = 3;
    private static final int SNEEZE_COLOR = 0xFFB9A6D6;
    private static final int FIREBALL_COLOR = 0xFFB565FF;
    private static final int FLAMES_COLOR = 0xFF8A2BE2;
    private static final int MARK_COLOR = 0xFFFFFFFF;

    // Só no cliente: o tamanho das garras de cada jogador (id de rede → {tick anterior, tick atual})
    private static final Map<Integer, float[]> GROWTH = new HashMap<>();
    // gameTime em que o fôlego começou (-1 = sem fôlego)
    private static long inhaleStart = -1L;
    // O clique de usar / de ataque já foi usado pelas garras e o botão ainda está seguro (segurar não repete)
    private static boolean useConsumed;
    private static boolean attackConsumed;

    private DragonFragmentClient() {}

    // ===== Registros =====

    @SubscribeEvent
    public static void registerEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(FragmentoDragaoRegistry.PURPLE_FIREBALL.get(), PurpleFireballRenderer::new);
        event.registerEntityRenderer(FragmentoDragaoRegistry.CLAW_GRIP.get(), NoopRenderer::new);
    }

    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            EntityRenderer<? extends Player> renderer = event.getSkin(skin);
            if (renderer instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new DragonClawsLayer(playerRenderer));
            }
        }
    }

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, BREATH_LAYER, DragonFragmentClient::renderBreath);
    }

    // ===== As garras crescendo =====

    public static float clawGrowth(Player player, float partialTick) {
        float[] growth = GROWTH.get(player.getId());
        return growth == null ? 0.0f : Mth.lerp(partialTick, growth[0], growth[1]);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.getConnection() == null) {
            GROWTH.clear();
            inhaleStart = -1L;
            useConsumed = false;
            attackConsumed = false;
            return;
        }
        for (AbstractClientPlayer player : level.players()) {
            boolean out = DragonFragment.hasFlag(player, DragonFragment.FLAG_CLAWS);
            float[] growth = GROWTH.get(player.getId());
            if (growth == null) {
                if (!out) {
                    continue;
                }
                growth = new float[2];
                GROWTH.put(player.getId(), growth);
            }
            growth[0] = growth[1];
            growth[1] = out ? Math.min(1.0f, growth[1] + GROW_STEP) : Math.max(0.0f, growth[1] - RETRACT_STEP);
        }
        GROWTH.entrySet().removeIf(entry -> entry.getValue()[0] <= 0.0f && entry.getValue()[1] <= 0.0f
                || !(level.getEntity(entry.getKey()) instanceof Player));

        LocalPlayer me = minecraft.player;
        boolean inhaling = me != null && DragonFragment.hasFlag(me, DragonFragment.FLAG_INHALING);
        if (!inhaling) {
            inhaleStart = -1L;
        } else if (inhaleStart < 0L) {
            inhaleStart = level.getGameTime();
        }
        if (!minecraft.options.keyUse.isDown()) {
            useConsumed = false;
        }
        if (!minecraft.options.keyAttack.isDown()) {
            attackConsumed = false;
        }
    }

    // ===== Primeira pessoa =====

    // A mão vazia na primeira pessoa: o braço fica no ombro com o balanço parado do PlayerRenderer.renderHand (z ±0,1)
    @SubscribeEvent
    public static void onRenderArm(RenderArmEvent event) {
        AbstractClientPlayer player = event.getPlayer();
        float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        float growth = clawGrowth(player, partialTick);
        if (growth <= 0.0f) {
            return;
        }
        boolean right = event.getArm() == HumanoidArm.RIGHT;
        boolean slim = DragonClawsLayer.isSlim(player);
        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        poseStack.translate((right ? -5.0f : 5.0f) / 16.0f, (slim ? 2.5f : 2.0f) / 16.0f, 0.0f);
        poseStack.mulPose(new Quaternionf().rotationZ(right ? 0.1f : -0.1f));
        DragonClawsLayer.renderArm(poseStack, event.getMultiBufferSource().getBuffer(
                RenderType.entityCutoutNoCull(DragonClawsLayer.TEXTURE)),
                event.getPackedLight(), OverlayTexture.NO_OVERLAY, right, slim, growth);
        poseStack.popPose();
    }

    // ===== Os braços esticados com alguém seguro =====

    // Depois de o vanilla escolher as poses dos braços (pelos itens nas mãos) e antes de montar o modelo
    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (!DragonFragment.hasFlag(event.getEntity(), DragonFragment.FLAG_GRIPPING)) {
            return;
        }
        PlayerModel<AbstractClientPlayer> model = event.getRenderer().getModel();
        HumanoidModel.ArmPose pose = GRIP_POSE.getValue();
        model.rightArmPose = pose;
        model.leftArmPose = pose;
    }

    private static void poseGripArm(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        ModelPart part = arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
        part.xRot = model.head.xRot - Mth.HALF_PI;
        part.yRot = model.head.yRot;
        part.zRot = 0.0f;
    }

    // ===== Os cliques com as garras para fora =====

    @SubscribeEvent
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me == null || me.isSpectator() || !DragonFragment.hasFlag(me, DragonFragment.FLAG_CLAWS)) {
            return;
        }
        boolean gripping = DragonFragment.hasFlag(me, DragonFragment.FLAG_GRIPPING);
        if (event.isAttack()) {
            if (gripping) {
                event.setCanceled(true);
                event.setSwingHand(!attackConsumed);
                if (!attackConsumed) {
                    attackConsumed = true;
                    send(DragonClaws.ACTION_THROW, -1);
                }
            }
            return;
        }
        if (!event.isUseItem()) {
            return;
        }
        if (useConsumed) {
            event.setCanceled(true);
            event.setSwingHand(false);
            return;
        }
        if (gripping) {
            event.setCanceled(true);
            event.setSwingHand(true);
            useConsumed = true;
            send(DragonClaws.ACTION_DROP, -1);
            return;
        }
        Entity target = grabTarget(me);
        if (target != null) {
            event.setCanceled(true);
            event.setSwingHand(true);
            useConsumed = true;
            send(DragonClaws.ACTION_GRAB, target.getId());
        }
    }

    private static void send(byte action, int target) {
        PacketDistributor.sendToServer(new DragonClawPayload(action, target));
    }

    // A primeira criatura ou jogador na mira a até 4 blocos (sem bloco no caminho)
    @Nullable
    private static Entity grabTarget(LocalPlayer me) {
        Vec3 eye = me.getEyePosition(1.0f);
        Vec3 end = eye.add(me.getViewVector(1.0f).scale(DragonClaws.GRAB_RANGE));
        BlockHitResult block = me.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, me));
        if (block.getType() != HitResult.Type.MISS) {
            end = block.getLocation();
        }
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(me, eye, end, new AABB(eye, end).inflate(1.0),
                entity -> entity instanceof LivingEntity && !entity.isSpectator() && entity.isPickable()
                        && !(entity instanceof ArmorStand),
                eye.distanceToSqr(end));
        return hit == null ? null : hit.getEntity();
    }

    // ===== A barra do fôlego =====

    // Embaixo da mira: enche em 10s, com as marcas de onde o espirro vira bola de fogo e a bola vira lança-chamas
    private static void renderBreath(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null || minecraft.options.hideGui || inhaleStart < 0L) {
            return;
        }
        float elapsed = minecraft.level.getGameTime() - inhaleStart + deltaTracker.getGameTimeDeltaPartialTick(false);
        float progress = Math.clamp(elapsed / PurpleBreath.MAX_CHARGE_TICKS, 0.0f, 1.0f);
        String label;
        int color;
        if (elapsed < PurpleBreath.SNEEZE_MAX_TICKS) {
            label = "Espirro";
            color = SNEEZE_COLOR;
        } else if (elapsed <= PurpleBreath.FIREBALL_MAX_TICKS) {
            label = "Bola de fogo";
            color = FIREBALL_COLOR;
        } else {
            label = String.format(Locale.ROOT, "Lança-chamas: %.1fs",
                    Math.min(elapsed, PurpleBreath.MAX_CHARGE_TICKS) / 20.0f).replace('.', ',');
            color = FLAMES_COLOR;
        }
        int x = graphics.guiWidth() / 2 - BAR_WIDTH / 2;
        int y = graphics.guiHeight() / 2 + 12;
        graphics.fill(x - 1, y - 1, x + BAR_WIDTH + 1, y + BAR_HEIGHT + 1, 0xAA000000);
        graphics.fill(x, y, x + Math.round(BAR_WIDTH * progress), y + BAR_HEIGHT, color);
        int fireballMark = x + Math.round(BAR_WIDTH * (float) PurpleBreath.FIREBALL_MAX_TICKS / PurpleBreath.MAX_CHARGE_TICKS);
        graphics.fill(fireballMark, y - 1, fireballMark + 1, y + BAR_HEIGHT + 1, MARK_COLOR);
        graphics.drawCenteredString(minecraft.font, label, graphics.guiWidth() / 2, y + BAR_HEIGHT + 3,
                progress >= 1.0f ? 0xFFFFFFFF : color);
    }
}
