package com.drigohhh.megusmporigins.util;

import net.minecraft.ChatFormatting;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.scores.PlayerTeam;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Um grupo de contornos que só cada jogador vê (ver PrivateGlow), na cor de um time que só existe no cliente dele.
// É o mesmo esquema do O conhecimento é o seu sol (Réplica de Ícarus), separado para ser reaproveitado. Usado pela
// Ecolocalização Sísmica (Encrid). Cada skill cria o seu, com o seu time e a sua cor.
// - show: o jogador passa a ver exatamente estas entidades brilhando (acende as novas e apaga as que saíram);
// - tick: chamado a cada tick, religa o brilho quando o servidor reenvia as flags reais e larga quem sumiu;
// - clear: apaga tudo; forget: o jogador saiu do jogo (o cliente esquece o time e ele é mandado de novo).
public final class PrivateGlowTracker {
    // O servidor ressincroniza as flags reais quando a entidade volta ao alcance de visão: reenvia de tempos em tempos
    private static final int RESEND_INTERVAL = 10;

    private final PlayerTeam team;
    // Quem cada jogador está vendo brilhar, pelo id da entidade
    private final Map<UUID, Map<Integer, Lit>> lit = new HashMap<>();
    private final Set<UUID> teamSent = new HashSet<>();

    private static final class Lit {
        final Entity entity;
        byte realFlags;
        boolean inTeam;

        Lit(Entity entity) {
            this.entity = entity;
        }
    }

    public PrivateGlowTracker(String teamName, ChatFormatting color) {
        this.team = PrivateGlow.createTeam(teamName, color);
    }

    public void show(ServerPlayer viewer, Collection<? extends Entity> entities) {
        Map<Integer, Lit> current = lit.computeIfAbsent(viewer.getUUID(), id -> new HashMap<>());
        Set<Integer> wanted = new HashSet<>();
        for (Entity entity : entities) {
            wanted.add(entity.getId());
            if (!current.containsKey(entity.getId())) {
                Lit entry = new Lit(entity);
                current.put(entity.getId(), entry);
                start(viewer, entry);
            }
        }
        for (Iterator<Lit> it = current.values().iterator(); it.hasNext(); ) {
            Lit entry = it.next();
            if (!wanted.contains(entry.entity.getId())) {
                stop(viewer, entry);
                it.remove();
            }
        }
    }

    public void tick(ServerPlayer viewer, long now) {
        Map<Integer, Lit> current = lit.get(viewer.getUUID());
        if (current == null) {
            return;
        }
        for (Iterator<Lit> it = current.values().iterator(); it.hasNext(); ) {
            Lit entry = it.next();
            if (isGone(viewer, entry)) {
                stop(viewer, entry);
                it.remove();
            } else {
                refresh(viewer, entry, now);
            }
        }
    }

    public void clear(ServerPlayer viewer) {
        Map<Integer, Lit> current = lit.remove(viewer.getUUID());
        if (current != null) {
            for (Lit entry : current.values()) {
                stop(viewer, entry);
            }
        }
    }

    public void forget(UUID viewer) {
        lit.remove(viewer);
        teamSent.remove(viewer);
    }

    private void start(ServerPlayer viewer, Lit entry) {
        entry.realFlags = PrivateGlow.realFlags(entry.entity);
        PrivateGlow.sendFlags(viewer, entry.entity, (byte) (entry.realFlags | PrivateGlow.GLOWING_FLAG));
        // Quem já tem time no servidor (ex.: o do NameHide) mantém o time e brilha na cor dele
        if (entry.entity.getTeam() == null) {
            if (teamSent.add(viewer.getUUID())) {
                viewer.connection.send(ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(team, true));
            }
            viewer.connection.send(ClientboundSetPlayerTeamPacket.createPlayerPacket(
                    team, entry.entity.getScoreboardName(), ClientboundSetPlayerTeamPacket.Action.ADD));
            entry.inTeam = true;
        }
    }

    // Quando as flags reais mudam (agachar, correr, pegar fogo) o servidor as reenvia sem o brilho: liga de novo
    private void refresh(ServerPlayer viewer, Lit entry, long now) {
        byte real = PrivateGlow.realFlags(entry.entity);
        if (real != entry.realFlags || now % RESEND_INTERVAL == 0) {
            entry.realFlags = real;
            PrivateGlow.sendFlags(viewer, entry.entity, (byte) (real | PrivateGlow.GLOWING_FLAG));
        }
    }

    private void stop(ServerPlayer viewer, Lit entry) {
        if (!isGone(viewer, entry)) {
            PrivateGlow.sendFlags(viewer, entry.entity, PrivateGlow.realFlags(entry.entity));
        }
        if (entry.inTeam) {
            viewer.connection.send(ClientboundSetPlayerTeamPacket.createPlayerPacket(
                    team, entry.entity.getScoreboardName(), ClientboundSetPlayerTeamPacket.Action.REMOVE));
        }
    }

    private static boolean isGone(ServerPlayer viewer, Lit entry) {
        return entry.entity.isRemoved() || entry.entity.level() != viewer.level();
    }
}
