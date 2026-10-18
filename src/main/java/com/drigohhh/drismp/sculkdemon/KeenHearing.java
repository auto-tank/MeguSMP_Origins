package com.drigohhh.drismp.sculkdemon;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.registry.sculkdemon.SculkDemonRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.GameEventTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Audição Aguçada: toda vibração (o mesmo sistema que o Warden e o sensor de sculk ouvem) causada por uma entidade
// a até 16 blocos de um Sculk Demon deixa essa entidade com contorno ciano por 6s, visível só para ele.
// Nada muda no mundo: o servidor manda ao Sculk Demon pacotes vanilla com a flag de brilho ligada e põe a entidade
// num time ciano que só existe no cliente dele. A cegueira (olhos atrofiados) fica em AtrophiedEyes.
@EventBusSubscriber(modid = DriSMP.MODID)
public final class KeenHearing {
    private static final double HEARING_RANGE = 16.0;
    private static final int HIGHLIGHT_TICKS = 20 * 6;
    // O servidor ressincroniza as flags reais quando a entidade volta ao alcance de visão: reenvia de tempos em tempos
    private static final int RESEND_INTERVAL = 10;
    private static final byte GLOWING_FLAG = 1 << 6;

    // Time que só existe no cliente de cada Sculk Demon (nunca entra no placar do servidor)
    private static final PlayerTeam HEARING_TEAM = createTeam();

    // Entidades que cada Sculk Demon está ouvindo, pelo id da entidade
    private static final Map<UUID, Map<Integer, Heard>> HEARD = new HashMap<>();
    private static final Set<UUID> TEAM_SENT = new HashSet<>();

    private KeenHearing() {}

    private static final class Heard {
        private final Entity entity;
        private long expiresAt;
        private byte realFlags;
        private boolean inTeam;

        private Heard(Entity entity) {
            this.entity = entity;
        }
    }

    @SubscribeEvent
    public static void onGameEvent(VanillaGameEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !event.getVanillaEvent().is(GameEventTags.VIBRATIONS)) {
            return;
        }
        Entity source = event.getContext().sourceEntity();
        if (source == null || !isAudible(source, event)) {
            return;
        }

        Vec3 position = event.getEventPosition();
        long now = level.getGameTime();
        for (ServerPlayer listener : level.players()) {
            if (listener != source && hasKeenHearing(listener) && !OldSeal.isSealed(listener)
                    && listener.position().closerThan(position, HEARING_RANGE)) {
                hear(listener, source, now);
            }
        }
    }

    // Mesmas regras do sensor de sculk: espectador não vibra, agachar abafa passos e lã abafa o que acontece nela
    private static boolean isAudible(Entity source, VanillaGameEvent event) {
        if (source.isSpectator() || source.dampensVibrations()) {
            return false;
        }
        if (source.isSteppingCarefully() && event.getVanillaEvent().is(GameEventTags.IGNORE_VIBRATIONS_SNEAKING)) {
            return false;
        }
        BlockState affected = event.getContext().affectedState();
        return affected == null || !affected.is(BlockTags.DAMPENS_VIBRATIONS);
    }

    private static void hear(ServerPlayer listener, Entity source, long now) {
        Map<Integer, Heard> heard = HEARD.computeIfAbsent(listener.getUUID(), id -> new HashMap<>());
        Heard entry = heard.get(source.getId());
        if (entry == null) {
            entry = new Heard(source);
            heard.put(source.getId(), entry);
            startHighlight(listener, entry);
        }
        entry.expiresAt = now + HIGHLIGHT_TICKS;
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        Iterator<Map.Entry<UUID, Map<Integer, Heard>>> listeners = HEARD.entrySet().iterator();
        while (listeners.hasNext()) {
            Map.Entry<UUID, Map<Integer, Heard>> entry = listeners.next();
            ServerPlayer listener = event.getServer().getPlayerList().getPlayer(entry.getKey());
            if (listener == null) {
                listeners.remove();
                continue;
            }

            // Perto de ametista (Velho Selo) o som é absorvido: os vultos somem na hora
            boolean stillHears = hasKeenHearing(listener) && !OldSeal.isSealed(listener);
            long now = listener.level().getGameTime();
            Iterator<Heard> it = entry.getValue().values().iterator();
            while (it.hasNext()) {
                Heard heard = it.next();
                boolean gone = heard.entity.isRemoved() || heard.entity.level() != listener.level();
                if (!stillHears || gone || now >= heard.expiresAt) {
                    stopHighlight(listener, heard, gone);
                    it.remove();
                } else {
                    refreshHighlight(listener, heard, now);
                }
            }
            if (entry.getValue().isEmpty()) {
                listeners.remove();
            }
        }
    }

    // O cliente esquece o time ao sair: na próxima vez ele é criado de novo
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        HEARD.remove(event.getEntity().getUUID());
        TEAM_SENT.remove(event.getEntity().getUUID());
    }

    private static void startHighlight(ServerPlayer listener, Heard heard) {
        heard.realFlags = realFlags(heard.entity);
        sendFlags(listener, heard.entity, (byte) (heard.realFlags | GLOWING_FLAG));

        // Quem já tem time no servidor (ex.: o do NameHide) mantém o time e brilha na cor dele
        if (heard.entity.getTeam() == null) {
            if (TEAM_SENT.add(listener.getUUID())) {
                listener.connection.send(ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(HEARING_TEAM, true));
            }
            listener.connection.send(ClientboundSetPlayerTeamPacket.createPlayerPacket(
                    HEARING_TEAM, heard.entity.getScoreboardName(), ClientboundSetPlayerTeamPacket.Action.ADD));
            heard.inTeam = true;
        }
    }

    // Quando as flags reais mudam (agachar, correr, pegar fogo) o servidor as reenvia sem o brilho: liga de novo
    private static void refreshHighlight(ServerPlayer listener, Heard heard, long now) {
        byte real = realFlags(heard.entity);
        if (real != heard.realFlags || now % RESEND_INTERVAL == 0) {
            heard.realFlags = real;
            sendFlags(listener, heard.entity, (byte) (real | GLOWING_FLAG));
        }
    }

    private static void stopHighlight(ServerPlayer listener, Heard heard, boolean gone) {
        if (!gone) {
            sendFlags(listener, heard.entity, realFlags(heard.entity));
        }
        if (heard.inTeam) {
            listener.connection.send(ClientboundSetPlayerTeamPacket.createPlayerPacket(
                    HEARING_TEAM, heard.entity.getScoreboardName(), ClientboundSetPlayerTeamPacket.Action.REMOVE));
        }
    }

    private static byte realFlags(Entity entity) {
        return entity.getEntityData().get(Entity.DATA_SHARED_FLAGS_ID);
    }

    private static void sendFlags(ServerPlayer listener, Entity entity, byte flags) {
        listener.connection.send(new ClientboundSetEntityDataPacket(entity.getId(),
                List.of(SynchedEntityData.DataValue.create(Entity.DATA_SHARED_FLAGS_ID, flags))));
    }

    // Vale nos dois lados: o atributo é sincronizado com o próprio jogador
    public static boolean hasKeenHearing(Player player) {
        return player.getAttributeValue(SculkDemonRegistry.KEEN_HEARING) > 0;
    }

    private static PlayerTeam createTeam() {
        PlayerTeam team = new PlayerTeam(new Scoreboard(), "drismp_keen_hearing");
        team.setColor(ChatFormatting.AQUA);
        return team;
    }
}
