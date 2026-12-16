package com.drigohhh.megusmporigins.phantomfantasia.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.particula.TheSeam;
import com.drigohhh.megusmporigins.phantomfantasia.GhostlyComposition;
import com.drigohhh.megusmporigins.phantomfantasia.MindlessDungeon;
import com.drigohhh.megusmporigins.phantomfantasia.Psychosis;
import com.drigohhh.megusmporigins.pinoquio.client.PlayerLoopSound;
import com.drigohhh.megusmporigins.registry.phantomfantasia.PhantomFantasiaRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.asm.enumextension.EnumProxy;
import net.neoforged.neoforge.client.IArmPoseTransformer;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

import java.util.Map;
import java.util.WeakHashMap;

// Mindless Dungeon, lado do cliente: quem conjura a psicose na forma fantasmagórica é desenhado com os braços erguidos
// e balançando, como o evocador conjurando (para todos por perto e para ele mesmo em terceira pessoa). Num corpo não:
// o corpo de um bicho não tem esses braços (e quem está num corpo já é desenhado como ele, ver PoltergeistClient).
// A pose é uma pose de braço nova do vanilla (HumanoidModel.ArmPose), criada pelo NeoForge a partir de
// META-INF/enumextensions.json com o transformador daqui.
// Nos backrooms, a ambiência toca em loop no volume Geral (mesmo com Música e Ambiente zerados), a 50% (no sounds.json).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class MindlessDungeonClient {
    // Lido pelo NeoForge ao criar a pose MEGUSMP_ORIGINS_MINDLESS_CAST (os parâmetros do construtor dela)
    public static final EnumProxy<HumanoidModel.ArmPose> SPELLCASTING_POSE = new EnumProxy<>(
            HumanoidModel.ArmPose.class, false, (IArmPoseTransformer) MindlessDungeonClient::poseArm);

    private static final Map<Player, PlayerLoopSound> AMBIENCE = new WeakHashMap<>();

    private MindlessDungeonClient() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        PlayerLoopSound.update(AMBIENCE, PhantomFantasiaRegistry.BACKROOMS_AMBIENT.get(), SoundSource.MASTER,
                MindlessDungeonClient::hearsBackrooms, 1.0f);
    }

    // Só o próprio jogador: o som de cada um que está lá tocaria de novo, por cima. A praia dos mortos da Partícula de
    // Deus (TheSeam) fica na mesma dimensão, mas não tem a ambiência dos backrooms
    private static boolean hearsBackrooms(Player player) {
        return player == Minecraft.getInstance().player && Psychosis.isBackrooms(player.level()) && !TheSeam.isIn(player);
    }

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
