package com.drigohhh.megusmporigins.ygvar;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

// Config de servidor da restrição do Cristal de Ygvar (YgvarRestriction): megusmp_origins-server.toml, na pasta
// serverconfig do mundo. Enquanto ela não carregou (o servidor ainda subindo), vale o padrão: restrição ligada.
public final class YgvarConfig {
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue ACTIVE;
    private static final ModConfigSpec.BooleanValue IGNORE_CREATIVE_OP;
    private static final ModConfigSpec.ConfigValue<List<? extends String>> IGNORED_MENUS;
    private static final ModConfigSpec.ConfigValue<List<? extends String>> ALLOWED_MENUS;
    private static final ModConfigSpec.ConfigValue<String> MSG_REMOVED;
    private static final ModConfigSpec.ConfigValue<String> MSG_RETURNED;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        ACTIVE = builder
                .comment("Liga e desliga toda a restrição do Cristal de Ygvar (ele só pode ficar no inventário do jogador)")
                .define("ygvarRestricaoAtiva", true);
        IGNORE_CREATIVE_OP = builder
                .comment("Jogador no criativo COM permissão de OP (nível 2 ou mais) não sofre a checagem")
                .define("ygvarIgnorarCriativoOp", true);
        IGNORED_MENUS = builder
                .comment("IDs de MenuType de telas temporárias de outros mods que não contam como armazenamento",
                        "(os itens voltam ao jogador ao fechar), ex.: [\"mod:alguma_mesa\"]")
                .defineListAllowEmpty("ygvarIgnoredMenus", List.of(), () -> "", value -> value instanceof String);
        ALLOWED_MENUS = builder
                .comment("IDs de MenuType em que o cristal pode entrar no inventário do jogador sem ser apagado (o corpo",
                        "do mod Corpse, para pegar os itens de volta depois de morrer). Também não são checadas como armazenamento")
                .defineListAllowEmpty("ygvarMenusPermitidos",
                        List.of("corpse:corpse_inventory", "corpse:corpse_additional_items"), () -> "",
                        value -> value instanceof String);
        MSG_REMOVED = builder
                .comment("Chat, em vermelho, quando cristais guardados são apagados ao abrir a tela. {n} = quantidade")
                .define("ygvarMensagemRemovidos",
                        "{n} Cristal(is) de Ygvar guardado(s) aqui foi(ram) removido(s). Fale com um admin.");
        MSG_RETURNED = builder
                .comment("Actionbar quando o jogador tenta guardar o cristal e ele volta para o inventário")
                .define("ygvarMensagemDevolvido", "O Cristal de Ygvar só pode ficar no seu inventário.");
        SPEC = builder.build();
    }

    private YgvarConfig() {}

    public static boolean active() {
        return !SPEC.isLoaded() || ACTIVE.get();
    }

    static boolean ignoreCreativeOp() {
        return !SPEC.isLoaded() || IGNORE_CREATIVE_OP.get();
    }

    static List<? extends String> ignoredMenus() {
        return SPEC.isLoaded() ? IGNORED_MENUS.get() : List.of();
    }

    static List<? extends String> allowedMenus() {
        return SPEC.isLoaded() ? ALLOWED_MENUS.get() : ALLOWED_MENUS.getDefault();
    }

    static String removedMessage(int count) {
        String text = SPEC.isLoaded() ? MSG_REMOVED.get() : MSG_REMOVED.getDefault();
        return text.replace("{n}", Integer.toString(count));
    }

    static String returnedMessage() {
        return SPEC.isLoaded() ? MSG_RETURNED.get() : MSG_RETURNED.getDefault();
    }
}
