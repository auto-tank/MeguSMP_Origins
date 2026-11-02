package com.drigohhh.drismp.phantomfantasia.client;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.phantomfantasia.GhostlyComposition;
import com.drigohhh.drismp.phantomfantasia.MindlessDungeon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.asm.enumextension.EnumProxy;
import net.neoforged.neoforge.client.IArmPoseTransformer;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

// Mindless Dungeon, lado do cliente: quem conjura a psicose na forma fantasmagórica é desenhado com os braços erguidos
// e balançando, como o evocador conjurando (para todos por perto e para ele mesmo em terceira pessoa). Num corpo não:
// o corpo de um bicho não tem esses braços (e quem está num corpo já é desenhado como ele, ver PoltergeistClient).
// A pose é uma pose de braço nova do vanilla (HumanoidModel.ArmPose), criada pelo NeoForge a partir de
// META-INF/enumextensions.json com o transformador daqui.
@EventBusSubscriber(modid = DriSMP.MODID, value = Dist.CLIENT)
public final class MindlessDungeonClient {
    // Lido pelo NeoForge ao criar a pose DRISMP_MINDLESS_CAST (os parâmetros do construtor dela)
    public static final EnumProxy<HumanoidModel.ArmPose> SPELLCASTING_POSE = new EnumProxy<>(
            HumanoidModel.ArmPose.class, false, (IArmPoseTransformer) MindlessDungeonClient::poseArm);

    private MindlessDungeonClient() {}

    // Depois de o vanilla escolher as poses dos braços (pelos itens nas mãos) e antes de montar o modelo
    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        Player player = event.getEntity();
        if (!MindlessDungeon.isCasting(player) || !GhostlyComposition.isGhost(player)) {
            return;
        }
        PlayerModel<AbstractClientPlayer> model = event.getRenderer().getModel();
        HumanoidModel.ArmPose pose = SPELLCASTING_POSE.getValue();
        model.rightArmPose = pose;
        model.leftArmPose = pose;
    }

    // A mesma conta do IllagerModel conjurando: os braços abertos para cima (135°), balançando para frente e para trás
    private static void poseArm(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        float age = entity.tickCount + Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        ModelPart part = arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
        float side = arm == HumanoidArm.RIGHT ? 1.0f : -1.0f;
        part.xRot = Mth.cos(age * 0.6662f) * 0.25f;
        part.yRot = 0.0f;
        part.zRot = side * (float) (Math.PI * 3.0 / 4.0);
    }
}
