package com.drigohhh.megusmporigins.abysswalker;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.abysswalker.AbysswalkerRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Ender Lock: o efeito de quem foi levado para a arena do Hollow Break (HollowBreak o põe e tira; leite não cura).
// Enquanto dura, não há como escapar dali:
// - pérolas, fruta do coro, magias e qualquer teleporte que avise o jogo (EntityTeleportEvent) são cancelados, e os mobs
//   da arena também não se teleportam;
// - portais, fendas, comandos de casa e qualquer troca de dimensão são cancelados, menos os de um comando de OP e as
//   viagens forçadas do próprio mod, que trazem o jogador de volta (a psicose, a Repatriação);
// - as habilidades do mod que teleportam ou tiram o jogador de alcance (o Abyss Veil e o Fora do Rascunho) não
//   funcionam: as que são um comando só param em onCommand; a troca da Projeção de Duplicatas e o teleporte da Lâmina
//   Ilusória, que dividem a tecla com outra coisa, perguntam antes (refuse);
// - ninguém de fora chega até ele: o Portal da Yamato e o Abyssal Invitation não o alcançam.
// O próprio Abysswalker não recebe o Ender Lock na arena dele: lá o Abyss Veil, as pérolas e a fruta do coro funcionam
// (a arena o segura dentro dela), mas o Riftwalk, o Rift Anchor e o Abyssal Invitation continuam parados, porque
// abririam uma saída ou uma entrada (para sair, ele usa o Hollow Break de novo). Também ninguém de fora chega até ele
// (isHeld).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class EnderLock {
    private static final Set<String> BLOCKED_SKILLS = Set.of(
            "megusmp_origins_riftwalk", "megusmp_origins_rift_anchor", "megusmp_origins_abyss_veil",
            "megusmp_origins_abyssal_invitation", "megusmp_origins_yamato_portal", "megusmp_origins_trickster",
            "megusmp_origins_return_trace", "megusmp_origins_out_of_draft", "megusmp_origins_lethal_speed");
    // Paradas na arena até para quem não tem o Ender Lock (o Abysswalker dono dela)
    private static final Set<String> ARENA_BLOCKED_SKILLS = Set.of(
            "megusmp_origins_riftwalk", "megusmp_origins_rift_anchor", "megusmp_origins_abyssal_invitation");
    // Um portal tenta de novo a cada tick: o aviso sai no máximo uma vez por segundo
    private static final int MESSAGE_INTERVAL = 20;

    private static final Map<UUID, Integer> LAST_MESSAGE = new HashMap<>();

    private EnderLock() {}

    public static boolean isLocked(LivingEntity entity) {
        return entity.hasEffect(AbysswalkerRegistry.ENDER_LOCK);
    }

    // Dentro de uma arena do Hollow Break, com ou sem o Ender Lock (o Abysswalker dono dela não tem): nenhuma viagem de
    // fora chega até ele, e as que partiriam dele não saem
    public static boolean isHeld(LivingEntity entity) {
        return isLocked(entity) || HollowArena.isIn(entity);
    }

    // Preso: avisa o jogador e devolve true
    public static boolean refuse(ServerPlayer player) {
        if (!isLocked(player)) {
            return false;
        }
        warn(player, "message.megusmp_origins.ender_lock.locked");
        return true;
    }

    // Uma skill que abriria uma saída ou uma entrada na arena, onde quer que ele esteja nela
    private static boolean refuseInArena(ServerPlayer player) {
        if (!HollowArena.isIn(player)) {
            return false;
        }
        warn(player, "message.megusmp_origins.hollow_break.own_arena");
        return true;
    }

    private static void warn(ServerPlayer player, String key) {
        int now = player.server.getTickCount();
        Integer last = LAST_MESSAGE.get(player.getUUID());
        if (last == null || now - last >= MESSAGE_INTERVAL) {
            LAST_MESSAGE.put(player.getUUID(), now);
            player.displayClientMessage(Component.translatable(key).withStyle(ChatFormatting.LIGHT_PURPLE), true);
        }
    }

    @SubscribeEvent
    public static void onCommand(CommandEvent event) {
        if (event.isCanceled()
                || !(event.getParseResults().getContext().getSource().getEntity() instanceof ServerPlayer player)) {
            return;
        }
        String command = event.getParseResults().getReader().getString().trim();
        String name = (command.startsWith("/") ? command.substring(1) : command).split(" ", 2)[0];
        if (BLOCKED_SKILLS.contains(name) && refuse(player) || ARENA_BLOCKED_SKILLS.contains(name) && refuseInArena(player)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onTeleport(EntityTeleportEvent event) {
        if (event.isCanceled() || event instanceof EntityTeleportEvent.TeleportCommand
                || event instanceof EntityTeleportEvent.SpreadPlayersCommand) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer player ? refuse(player) : HollowArena.isIn(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onTravel(EntityTravelToDimensionEvent event) {
        if (!event.isCanceled() && event.getEntity() instanceof ServerPlayer player
                && !TheHollow.isFreeTravel(player.server) && refuse(player)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_MESSAGE.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        LAST_MESSAGE.clear();
    }
}
