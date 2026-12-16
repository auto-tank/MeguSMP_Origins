package com.drigohhh.drismp.clowntown.client;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.clowntown.Eggshell;
import com.drigohhh.drismp.phantomfantasia.client.MindlessDungeonClient;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

// Casca de Ovo, lado do cliente: quem está na pose é desenhado com os braços erguidos e balançando como o evocador (a
// mesma pose de braços da conjuração do Mindless Dungeon, MindlessDungeonClient.SPELLCASTING_POSE, só usada aqui), para
// todos por perto e para ela mesma em terceira pessoa
@EventBusSubscriber(modid = DriSMP.MODID, value = Dist.CLIENT)
public final class EggshellClient {
    private EggshellClient() {}

    // Depois de o vanilla escolher as poses dos braços (pelos itens nas mãos) e antes de montar o modelo
    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (!Eggshell.isPosing(event.getEntity())) {
            return;
        }
        PlayerModel<AbstractClientPlayer> model = event.getRenderer().getModel();
        HumanoidModel.ArmPose pose = MindlessDungeonClient.SPELLCASTING_POSE.getValue();
        model.rightArmPose = pose;
        model.leftArmPose = pose;
    }
}
