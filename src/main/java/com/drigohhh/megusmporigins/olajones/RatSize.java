package com.drigohhh.megusmporigins.olajones;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.List;

// O tamanho do Olajones Ratão (Rattuforme): 1/4 do tamanho normal.
// - Com o Pym instalado (opcional, sem dependência: só roda os comandos dele, como o export original da origem): o
//   tamanho vem do Pym ("pym scale entity"), que por baixo usa a escala base do Pehkui. O Pehkui encolhe junto a
//   velocidade, o alcance, os projéteis e os drops, então essas escalas são compensadas (x4) para ele jogar igual ao
//   modo vanilla: a velocidade, o alcance (-25%) e o resto continuam vindo do Rattuforme. O item na mão fica x2, como no
//   export. Sem o Pehkui (o Pym sozinho usa a escala vanilla), não há o que compensar.
// - Sem o Pym: a escala vanilla (minecraft:generic.scale), como o neoorigins:size_scaling fazia antes.
// Conferido a cada segundo (e na volta da morte e ao entrar): quem deixa de ser Olajones volta ao tamanho normal.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class RatSize {
    private static final double SCALE = 0.25;
    private static final int CHECK_INTERVAL = 20;
    // O Pym é reaplicado de tempos em tempos (a escala dele não é lida daqui): o mesmo valor não muda nada
    private static final int PYM_REFRESH_INTERVAL = 100;

    private static final ResourceLocation VANILLA_SCALE_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "olajones_size");
    // Marca de quem foi encolhido pelo Pym (para desfazer quando deixar de ser Olajones)
    private static final String PYM_TAG = "megusmp_origins_olajones_pym_size";
    // O modificador que o antigo neoorigins:size_scaling do Rattuforme deixava (neoorigins:size_<id do mod>_olajones_...): procurado só
    // por este trecho, que não depende do id do mod
    private static final String OLD_NEOORIGINS_MARK = "_olajones_";

    // As compensações do Pehkui: escala e o valor dela no Olajones
    private record Compensation(String type, String value) {}

    private static final List<Compensation> PEHKUI_COMPENSATIONS = List.of(
            new Compensation("pehkui:motion", "4"),
            new Compensation("pehkui:reach", "4"),
            new Compensation("pehkui:projectiles", "4"),
            new Compensation("pehkui:drops", "4"),
            new Compensation("pehkui:held_item", "2"));

    private RatSize() {}

    private static boolean pymLoaded() {
        return ModList.get().isLoaded("pym");
    }

    private static boolean pehkuiLoaded() {
        return ModList.get().isLoaded("pehkui");
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % CHECK_INTERVAL == 0) {
            update(player, player.tickCount % PYM_REFRESH_INTERVAL == 0);
        }
    }

    // Na volta da morte a escala base do Pehkui não vem junto: reaplica na hora
    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            update(player, true);
        }
    }

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            update(player, true);
        }
    }

    private static void update(ServerPlayer player, boolean refreshPym) {
        clearOldNeoOriginsScale(player);
        boolean olajones = ShrinkRay.isOlajones(player);
        CompoundTag data = player.getPersistentData();

        if (pymLoaded()) {
            removeVanillaScale(player);
            if (olajones && (refreshPym || !data.getBoolean(PYM_TAG))) {
                applyPym(player);
                data.putBoolean(PYM_TAG, true);
            } else if (!olajones && data.getBoolean(PYM_TAG)) {
                resetPym(player);
                data.remove(PYM_TAG);
            }
            return;
        }

        // Sem o Pym
        data.remove(PYM_TAG);
        if (olajones) {
            AttributeInstance scale = player.getAttribute(Attributes.SCALE);
            if (scale != null && !scale.hasModifier(VANILLA_SCALE_ID)) {
                scale.addTransientModifier(new AttributeModifier(VANILLA_SCALE_ID, SCALE - 1.0, AttributeModifier.Operation.ADD_VALUE));
            }
        } else {
            removeVanillaScale(player);
        }
    }

    private static void applyPym(ServerPlayer player) {
        run(player, "pym scale entity @s set " + SCALE);
        if (pehkuiLoaded()) {
            for (Compensation compensation : PEHKUI_COMPENSATIONS) {
                run(player, "scale set " + compensation.type() + " " + compensation.value() + " @s");
                run(player, "scale persist set " + compensation.type() + " true @s");
            }
        }
    }

    private static void resetPym(ServerPlayer player) {
        run(player, "pym scale entity @s set 1");
        if (pehkuiLoaded()) {
            for (Compensation compensation : PEHKUI_COMPENSATIONS) {
                run(player, "scale set " + compensation.type() + " 1 @s");
                run(player, "scale persist set " + compensation.type() + " false @s");
            }
        }
    }

    // Como o jogador, com permissão de op e sem mensagens no chat
    private static void run(ServerPlayer player, String command) {
        CommandSourceStack source = player.createCommandSourceStack().withPermission(4).withSuppressedOutput();
        player.server.getCommands().performPrefixedCommand(source, command);
    }

    private static void removeVanillaScale(ServerPlayer player) {
        AttributeInstance scale = player.getAttribute(Attributes.SCALE);
        if (scale != null && scale.hasModifier(VANILLA_SCALE_ID)) {
            scale.removeModifier(VANILLA_SCALE_ID);
        }
    }

    // Quem já era Olajones antes da troca ainda pode ter o modificador do antigo size_scaling (somaria com o Pym)
    private static void clearOldNeoOriginsScale(ServerPlayer player) {
        removeMarked(player, Attributes.SCALE);
    }

    private static void removeMarked(ServerPlayer player, Holder<Attribute> attribute) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        for (AttributeModifier modifier : List.copyOf(instance.getModifiers())) {
            ResourceLocation id = modifier.id();
            if ("neoorigins".equals(id.getNamespace()) && id.getPath().contains(OLD_NEOORIGINS_MARK)) {
                instance.removeModifier(id);
            }
        }
    }
}
