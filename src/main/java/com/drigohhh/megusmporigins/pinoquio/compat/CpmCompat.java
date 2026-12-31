package com.drigohhh.megusmporigins.pinoquio.compat;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.tom.cpm.api.IClientAPI;
import com.tom.cpm.api.ICommonAPI;
import com.tom.cpm.api.ICPMPlugin;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.InterModComms;
import net.neoforged.fml.event.lifecycle.InterModEnqueueEvent;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.function.Supplier;

// Customizable Player Models: na forma de coração, o modelo do Pinóquio vira o do coração com braços e pernas.
// O projeto do editor fica em data/megusmp_origins/cpm/heart_morph.cpmproject; o que o mod usa é a exportação dele no modo
// "Base64 String" (a mesma do comando /cpm setskin), salva como texto em data/megusmp_origins/cpm/heart_morph_base64.txt.
// O modelo aparece do tamanho em que foi feito: o MeguSMP Origins só muda o tamanho de jogo (hitbox e olhos de 1 bloco, ver
// ClockworkRules.onSize). Enquanto o texto não existir, a forma de coração tem o modelo normal do jogador.
// A Forma Verdadeira do Pinóquio Evoluído usa o mesmo caminho: projeto em data/megusmp_origins/cpm/true_form.cpmproject,
// exportação em data/megusmp_origins/cpm/true_form_base64.txt.
// O CPM recebe este plugin pelo IMC "api" (registrado em MeguSMPOrigins).
public final class CpmCompat implements ICPMPlugin {
    private static final String MODEL_PATH = "/data/megusmp_origins/cpm/heart_morph_base64.txt";
    private static final String TRUE_FORM_PATH = "/data/megusmp_origins/cpm/true_form_base64.txt";

    @Nullable
    private static ICommonAPI api;
    // Os modelos em Base64, como a API pede; vazio se o arquivo não existe
    @Nullable
    private static String model;
    @Nullable
    private static String trueFormModel;

    public static void onInterModEnqueue(InterModEnqueueEvent event) {
        Supplier<ICPMPlugin> plugin = CpmCompat::new;
        InterModComms.sendTo("cpm", "api", () -> plugin);
    }

    @Override
    public void initClient(IClientAPI clientApi) {}

    @Override
    public void initCommon(ICommonAPI commonApi) {
        api = commonApi;
    }

    @Override
    public String getOwnerModId() {
        return MeguSMPOrigins.MODID;
    }

    // Forçado (passa por cima do modelo que o jogador escolheu) e não persistente (o MeguSMP Origins põe de novo no login)
    public static void setHeartModel(ServerPlayer player) {
        String heart = model();
        if (api != null && heart != null) {
            api.setPlayerModel(Player.class, player, heart, true, false);
        }
    }

    // A Forma Verdadeira, do mesmo jeito: forçado e não persistente
    public static void setTrueFormModel(ServerPlayer player) {
        if (trueFormModel == null) {
            trueFormModel = read(TRUE_FORM_PATH);
        }
        if (api != null && !trueFormModel.isEmpty()) {
            api.setPlayerModel(Player.class, player, trueFormModel, true, false);
        }
    }

    // Devolve o modelo que o jogador usa normalmente
    public static void resetModel(ServerPlayer player) {
        if (api != null) {
            api.resetPlayerModel(Player.class, player);
        }
    }

    @Nullable
    private static String model() {
        if (model == null) {
            model = read(MODEL_PATH);
        }
        return model.isEmpty() ? null : model;
    }

    // O texto da exportação, sem quebras de linha nem espaços que o editor de texto possa ter posto; vazio se não existe
    private static String read(String path) {
        try (InputStream in = CpmCompat.class.getResourceAsStream(path)) {
            return in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8).replaceAll("\\s", "");
        } catch (IOException e) {
            MeguSMPOrigins.LOGGER.warn("[MeguSMP Origins] Não deu para ler o modelo do CPM {}", path, e);
            return "";
        }
    }
}
