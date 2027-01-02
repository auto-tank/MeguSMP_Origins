package com.drigohhh.megusmporigins.corrompido.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.neoforged.fml.ModList;

import javax.annotation.Nullable;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.WeakHashMap;

// Se um jogador está desenhado com um modelo do Customizable Player Models. A API pública do CPM não diz isso, então
// vem do interno dele (testado no CPM 0.6.28a), por reflexão, sem dependência nova:
// MinecraftClientAccess.get().getDefinitionLoader().getLoadedPlayer(perfil).getModelDefinition().doRender().
// Sem o CPM instalado: ninguém usa modelo. Se o interno mudar numa atualização do CPM (a reflexão falha), todos passam
// a contar como usando modelo: o visual dos Corrompidos fica só com a auréola, que não depende do formato do modelo.
// A resposta de cada jogador fica guardada por 1s.
// useVanillaModel faz o CPM largar o modelo dele só neste desenho: quem some com o corpo para desenhar outro por cima (a
// armadura do Spectral Mist) precisa das peças normais do jogador, na pose certa.
public final class CpmModels {
    private static final int CACHE_TICKS = 20;

    private record Cached(boolean model, int tick) {}

    private static final Map<AbstractClientPlayer, Cached> CACHE = new WeakHashMap<>();
    private static boolean looked;
    private static boolean broken;
    @Nullable
    private static Method get;
    @Nullable
    private static Method getDefinitionLoader;
    @Nullable
    private static Method getLoadedPlayer;
    @Nullable
    private static Method getModelDefinition;
    @Nullable
    private static Method doRender;

    private static boolean lookedUnbind;
    @Nullable
    private static Object client;
    @Nullable
    private static Method unbind;

    private CpmModels() {}

    // Dentro do RenderPlayerEvent.Pre, depois do CPM (ele escuta com a prioridade normal): o mesmo que o CPM faz no
    // RenderPlayerEvent.Post, quando devolve o modelo normal (ClientBase.playerRenderPost); fazer de novo no Post não muda
    // nada. Se o interno dele mudou, o modelo do CPM só continua como estava
    public static void useVanillaModel(MultiBufferSource buffers, PlayerModel<?> model) {
        if (!lookedUnbind) {
            lookedUnbind = true;
            try {
                Class<?> type = Class.forName("com.tom.cpm.client.CustomPlayerModelsClient");
                client = type.getField("INSTANCE").get(null);
                unbind = type.getMethod("playerRenderPost", MultiBufferSource.class, PlayerModel.class);
            } catch (ReflectiveOperationException | RuntimeException e) {
                MeguSMPOrigins.LOGGER.warn("[MeguSMP Origins] Não deu para esconder os modelos do CPM (o interno do CPM "
                        + "mudou?): eles aparecem junto com a armadura espectral", e);
            }
        }
        if (unbind == null) {
            return;
        }
        try {
            unbind.invoke(client, buffers, model);
        } catch (ReflectiveOperationException | RuntimeException e) {
            unbind = null;
            MeguSMPOrigins.LOGGER.warn("[MeguSMP Origins] O CPM não devolveu o modelo normal do jogador", e);
        }
    }

    public static boolean usesModel(AbstractClientPlayer player) {
        Cached cached = CACHE.get(player);
        if (cached != null && Math.abs(player.tickCount - cached.tick()) < CACHE_TICKS) {
            return cached.model();
        }
        boolean model = lookUp(player);
        CACHE.put(player, new Cached(model, player.tickCount));
        return model;
    }

    private static boolean lookUp(AbstractClientPlayer player) {
        if (!looked) {
            looked = true;
            if (!ModList.get().isLoaded("cpm")) {
                return false;
            }
            find();
        }
        if (get == null) {
            // CPM ausente (get nunca procurado) ou interno diferente (broken)
            return broken;
        }
        try {
            Object access = get.invoke(null);
            Object loader = access == null ? null : getDefinitionLoader.invoke(access);
            Object cpmPlayer = loader == null ? null : getLoadedPlayer.invoke(loader, player.getGameProfile());
            if (cpmPlayer == null) {
                return false;
            }
            Object definition = getModelDefinition(cpmPlayer);
            return definition != null && (boolean) doRender(definition);
        } catch (InvocationTargetException e) {
            // O CPM falhou com este jogador (modelo com erro, carregando...): só ele fica com a auréola por agora
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            fail(e);
            return true;
        }
    }

    private static void find() {
        try {
            Class<?> access = Class.forName("com.tom.cpm.shared.MinecraftClientAccess");
            get = access.getMethod("get");
            getDefinitionLoader = access.getMethod("getDefinitionLoader");
            Class<?> loader = Class.forName("com.tom.cpm.shared.definition.ModelDefinitionLoader");
            getLoadedPlayer = loader.getMethod("getLoadedPlayer", Object.class);
            Class<?> cpmPlayer = Class.forName("com.tom.cpm.shared.config.Player");
            getModelDefinition = cpmPlayer.getMethod("getModelDefinition");
            Class<?> definition = Class.forName("com.tom.cpm.shared.definition.ModelDefinition");
            doRender = definition.getMethod("doRender");
        } catch (ReflectiveOperationException | RuntimeException e) {
            fail(e);
        }
    }

    private static Object getModelDefinition(Object cpmPlayer) throws ReflectiveOperationException {
        return getModelDefinition.invoke(cpmPlayer);
    }

    private static Object doRender(Object definition) throws ReflectiveOperationException {
        return doRender.invoke(definition);
    }

    private static void fail(Throwable e) {
        if (!broken) {
            MeguSMPOrigins.LOGGER.warn("[MeguSMP Origins] Não deu para saber quem usa modelo do CPM (o interno do CPM "
                    + "mudou?): o visual dos Corrompidos fica só com a auréola para todos", e);
        }
        broken = true;
        get = null;
    }
}
