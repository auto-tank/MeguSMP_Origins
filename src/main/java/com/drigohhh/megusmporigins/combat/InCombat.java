package com.drigohhh.megusmporigins.combat;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.compat.PlayerReviveCompat;
import com.drigohhh.megusmporigins.monarca.Spectres;
import com.drigohhh.megusmporigins.phantomfantasia.Psychosis;
import com.drigohhh.megusmporigins.registry.combat.CombatRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

// In-Combat (vale para todos os jogadores, fora do criativo e do espectador): só quem LEVA um golpe que causa dano, de
// jogador ou de mob hostil (inclusive flechas, habilidades e os espectros do Monarca, que contam como o dono), entra em
// combate; quem bate só entra se também levar. Cada fonte (quem bateu) segura o combate por 60s, renovados a cada golpe
// dela, e larga na hora se morrer, sair do jogo ou sumir do mundo; o combate acaba quando não sobra nenhuma fonte. O
// cliente mostra o letreiro (InCombatHud) pelo atributo megusmp_origins:in_combat. Nada fica bloqueado em combate.
// Combat log: quem sai do jogo (por vontade ou queda de conexão) ainda em combate com algum jogador morre de vez na
// hora, sem ficar caído no PlayerRevive; os itens ficam no corpo do Corpse ali mesmo, que o admin pode devolver com
// /megusmp_origins_restore (CombatLogRestore). Combate só contra mobs não mata ninguém ao sair. Quem está na psicose do Mindless
// Dungeon não morre (o corpo dele já está paralisado no mundo).
// "mb all" (ou "mball") no chat: quem escreve deixa de segurar em combate todos os jogadores em que bateu (só ele larga, as outras
// fontes continuam). O combate DELE não muda: se os dois se bateram, cada um precisa escrever para soltar o outro.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class InCombat {
    public static final ResourceKey<DamageType> COMBAT_LOG =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "combat_log"));
    private static final int COMBAT_TICKS = 60 * 20;
    private static final ResourceLocation STATE_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "in_combat_state");
    // "mb all" ou "mball" (sem espaço), sem diferenciar maiúsculas
    private static final String MB_ALL = "mb all";
    private static final String MB_ALL_JOINED = "mball";

    // Um golpe de uma fonte: até quando ela segura o combate e se é um jogador
    private record Hit(long until, boolean player) {}

    // Só no servidor, pelo relógio do Overworld (o mesmo em todas as dimensões): quem está em combate → as fontes que o
    // seguram (quem bateu nele)
    private static final Map<UUID, Map<UUID, Hit>> COMBAT = new HashMap<>();

    private InCombat() {}

    // Vale nos dois lados: o atributo é sincronizado
    public static boolean isInCombat(Player player) {
        return player.getAttributeValue(CombatRegistry.IN_COMBAT) > 0;
    }

    // Só no servidor: algum jogador o segura em combate (e não só mobs)
    public static boolean isInCombatWithPlayer(ServerPlayer player) {
        Map<UUID, Hit> hits = COMBAT.get(player.getUUID());
        return hits != null && lastPlayerHit(hits, player.server.overworld().getGameTime()) != null;
    }

    // Só golpes que causaram dano de verdade (inclusive o que só tirou corações de absorção): os cancelados (um
    // fantasma intocável, alguém no véu) e os zerados (o DirectAuth zera o dano em quem ainda não fez login, parado no
    // spawn) não põem ninguém em combate; senão daria para matar por combat log quem demora a logar
    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        if (event.getNewDamage() <= 0 && event.getReduction(DamageContainer.Reduction.ABSORPTION) <= 0) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer victim) {
            hit(victim, event.getSource());
        }
    }

    // Conta um golpe em quem levou, com as mesmas regras de cima (fonte jogador ou mob hostil, fora do criativo e do
    // espectador). Para golpes que de propósito chegam zerados mas ainda devem pôr em combate: a Assimilação de Magias
    // (imunidade/MagicAssimilation) anula o dano mágico e o troca por absorção
    public static void hit(ServerPlayer victim, DamageSource source) {
        Entity attacker = attackerOf(source);
        if (attacker == null || attacker == victim
                || !(attacker instanceof Player || attacker instanceof Enemy) || victim.isCreative() || victim.isSpectator()) {
            return;
        }
        long now = victim.server.overworld().getGameTime();
        COMBAT.computeIfAbsent(victim.getUUID(), id -> new HashMap<>())
                .put(attacker.getUUID(), new Hit(now + COMBAT_TICKS, attacker instanceof Player));
        setState(victim, true);
    }

    // Quem causou o golpe; o espectro do Monarca conta como o dono
    @Nullable
    private static Entity attackerOf(DamageSource source) {
        Entity attacker = source.getEntity();
        ServerPlayer owner = Spectres.ownerOf(attacker);
        return owner != null ? owner : attacker;
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (COMBAT.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        long now = server.overworld().getGameTime();
        for (Iterator<Map.Entry<UUID, Map<UUID, Hit>>> it = COMBAT.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Map<UUID, Hit>> entry = it.next();
            entry.getValue().values().removeIf(hit -> hit.until() <= now);
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || entry.getValue().isEmpty() || player.isCreative() || player.isSpectator()) {
                it.remove();
                if (player != null) {
                    setState(player, false);
                }
            }
        }
    }

    // A morte acaba com o combate de quem morreu (o jogador renascido já vem sem o modificador) e solta quem ele segurava
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide || COMBAT.isEmpty()) {
            return;
        }
        if (entity instanceof ServerPlayer player && COMBAT.remove(player.getUUID()) != null) {
            setState(player, false);
        }
        releaseSource(entity.getServer(), entity.getUUID());
    }

    // Um mob que some do mundo sem morrer (despawn, chunk descarregado) também solta quem ele segurava; trocar de
    // dimensão não conta (ele continua existindo)
    @SubscribeEvent
    public static void onLeaveLevel(EntityLeaveLevelEvent event) {
        Entity entity = event.getEntity();
        if (COMBAT.isEmpty() || event.getLevel().isClientSide || !(entity instanceof LivingEntity) || entity instanceof Player
                || entity.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION) {
            return;
        }
        releaseSource(entity.getServer(), entity.getUUID());
    }

    // A fonte morreu, saiu do jogo ou sumiu: quem ela segurava em combate deixa de contar com ela (e sai do combate se
    // não sobrar mais nenhuma)
    private static void releaseSource(@Nullable MinecraftServer server, UUID source) {
        if (server == null) {
            return;
        }
        for (Iterator<Map.Entry<UUID, Map<UUID, Hit>>> it = COMBAT.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Map<UUID, Hit>> entry = it.next();
            if (entry.getValue().remove(source) != null && entry.getValue().isEmpty()) {
                it.remove();
                ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
                if (player != null) {
                    setState(player, false);
                }
            }
        }
    }

    // ===== mb all =====

    // A mensagem vai para o chat normalmente; a soltura roda no thread do servidor
    @SubscribeEvent
    public static void onChat(ServerChatEvent event) {
        String text = event.getRawText().trim();
        if (MB_ALL.equalsIgnoreCase(text) || MB_ALL_JOINED.equalsIgnoreCase(text)) {
            ServerPlayer player = event.getPlayer();
            player.server.execute(() -> forgive(player));
        }
    }

    // Tira quem escreveu de todos os combates que ele segura; quem não tiver outra fonte sai do combate na hora
    private static void forgive(ServerPlayer player) {
        MinecraftServer server = player.server;
        String name = player.getGameProfile().getName();
        int freed = 0;
        for (Iterator<Map.Entry<UUID, Map<UUID, Hit>>> it = COMBAT.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Map<UUID, Hit>> entry = it.next();
            if (entry.getValue().remove(player.getUUID()) == null) {
                continue;
            }
            freed++;
            ServerPlayer victim = server.getPlayerList().getPlayer(entry.getKey());
            boolean out = entry.getValue().isEmpty();
            if (out) {
                it.remove();
            }
            if (victim != null) {
                if (out) {
                    setState(victim, false);
                }
                victim.displayClientMessage(Component.literal(name + " deu mb all: " + (out ? "você saiu do combate"
                        : "ele não te segura mais em combate")).withStyle(ChatFormatting.GREEN), true);
            }
        }
        player.displayClientMessage(Component.literal(freed > 0
                ? "Você tirou " + freed + (freed == 1 ? " jogador" : " jogadores") + " do seu combate"
                : "Ninguém está em combate por sua causa").withStyle(freed > 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY),
                true);
    }

    // ===== Combat log =====

    // LOWEST: depois de todo o resto que roda ao sair (o Poltergeist já saiu do corpo, o Sculk Demon do chão, o
    // PlayerRevive já matou quem estava caído). Ainda antes de o jogador ser salvo, então ele volta morto. Quem ele
    // segurava em combate é solto (pela morte do combat log, ou aqui mesmo se ele não morrer).
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Map<UUID, Hit> hits = COMBAT.remove(player.getUUID());
        UUID opponent = hits == null ? null : lastPlayerHit(hits, player.server.overworld().getGameTime());
        if (opponent != null && !player.isDeadOrDying() && !player.isCreative() && !player.isSpectator()
                && !Psychosis.isInPsychosis(player)) {
            combatLog(player, opponent);
        }
        releaseSource(player.server, player.getUUID());
    }

    // O jogador que bateu por último entre os que ainda o seguram em combate, se houver algum
    @Nullable
    private static UUID lastPlayerHit(Map<UUID, Hit> hits, long now) {
        UUID last = null;
        long lastUntil = now;
        for (Map.Entry<UUID, Hit> entry : hits.entrySet()) {
            if (entry.getValue().player() && entry.getValue().until() > lastUntil) {
                last = entry.getKey();
                lastUntil = entry.getValue().until();
            }
        }
        return last;
    }

    // Morre de vez na hora. A mensagem de morte é a do combat log (com o último adversário, que leva a kill), mesmo
    // quando a morte em si vai pelo tipo de dano do PlayerRevive, para ele não deixar o jogador caído.
    private static void combatLog(ServerPlayer player, UUID lastOpponent) {
        DamageSource source = new DamageSource(player.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(COMBAT_LOG));
        ServerPlayer opponent = player.server.getPlayerList().getPlayer(lastOpponent);
        if (opponent != null) {
            player.setLastHurtByPlayer(opponent);
        }
        MeguSMPOrigins.LOGGER.info("[MeguSMP Origins] {} saiu do jogo em combate em {} {}", player.getGameProfile().getName(),
                player.level().dimension().location(), player.blockPosition().toShortString());
        CombatLogRestore.recordCorpse(player, () -> PlayerReviveCompat.killNow(player, source));
    }

    private static void setState(ServerPlayer player, boolean inCombat) {
        AttributeInstance instance = player.getAttribute(CombatRegistry.IN_COMBAT);
        if (instance == null || (instance.getModifier(STATE_ID) != null) == inCombat) {
            return;
        }
        if (inCombat) {
            instance.addOrUpdateTransientModifier(new AttributeModifier(STATE_ID, 1.0, AttributeModifier.Operation.ADD_VALUE));
        } else {
            instance.removeModifier(STATE_ID);
        }
    }

    // O relógio é o do mundo: num jogo sozinho, o mundo seguinte começa do zero. E o servidor desligando tira todos do
    // jogo, o que não pode contar como combat log.
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        COMBAT.clear();
    }
}
