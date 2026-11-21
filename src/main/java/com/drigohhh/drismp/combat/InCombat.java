package com.drigohhh.drismp.combat;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.compat.PlayerReviveCompat;
import com.drigohhh.drismp.monarca.Spectres;
import com.drigohhh.drismp.phantomfantasia.Psychosis;
import com.drigohhh.drismp.registry.combat.CombatRegistry;
import net.minecraft.core.registries.Registries;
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

// In-Combat (vale para todos os jogadores, fora do criativo e do espectador): dar ou levar um golpe que causa dano, de
// jogador ou de mob hostil (inclusive flechas, habilidades e os espectros do Monarca, que contam como o dono), põe em combate
// por 60s, renovados a cada golpe. O cliente mostra o letreiro (InCombatHud) pelo atributo drismp:in_combat. Nada fica
// bloqueado em combate.
// Combat log: quem sai do jogo (por vontade ou queda de conexão) tendo dado ou levado golpe de jogador nesses 60s
// morre de vez na hora, sem ficar caído no PlayerRevive; os itens ficam no corpo do Corpse ali mesmo, que o admin pode
// devolver com /drismp_restore (CombatLogRestore). Combate só contra mobs não mata ninguém ao sair. Quem está na
// psicose do Mindless Dungeon não morre (o corpo dele já está paralisado no mundo).
@EventBusSubscriber(modid = DriSMP.MODID)
public final class InCombat {
    public static final ResourceKey<DamageType> COMBAT_LOG =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "combat_log"));
    private static final int COMBAT_TICKS = 60 * 20;
    private static final ResourceLocation STATE_ID = ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "in_combat_state");

    private static final class Combat {
        long until;
        long pvpUntil;
        @Nullable
        UUID lastOpponent;
    }

    // Só no servidor, pelo relógio do Overworld (o mesmo em todas as dimensões)
    private static final Map<UUID, Combat> COMBAT = new HashMap<>();

    private InCombat() {}

    // Vale nos dois lados: o atributo é sincronizado
    public static boolean isInCombat(Player player) {
        return player.getAttributeValue(CombatRegistry.IN_COMBAT) > 0;
    }

    // Só golpes que causaram dano de verdade (inclusive o que só tirou corações de absorção): os cancelados (um
    // fantasma intocável, alguém no véu) e os zerados (o DirectAuth zera o dano em quem ainda não fez login, parado no
    // spawn) não põem ninguém em combate; senão daria para matar por combat log quem demora a logar
    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        if (event.getNewDamage() <= 0 && event.getReduction(DamageContainer.Reduction.ABSORPTION) <= 0) {
            return;
        }
        LivingEntity victim = event.getEntity();
        Entity attacker = attackerOf(event.getSource());
        if (victim.level().isClientSide || attacker == null || attacker == victim) {
            return;
        }
        boolean pvp = victim instanceof Player && attacker instanceof Player;
        if (victim instanceof ServerPlayer player && (pvp || attacker instanceof Enemy)) {
            tag(player, pvp ? attacker : null);
        }
        if (attacker instanceof ServerPlayer player && (pvp || victim instanceof Enemy)) {
            tag(player, pvp ? victim : null);
        }
    }

    // Quem causou o golpe; o espectro do Monarca conta como o dono
    @Nullable
    private static Entity attackerOf(DamageSource source) {
        Entity attacker = source.getEntity();
        ServerPlayer owner = Spectres.ownerOf(attacker);
        return owner != null ? owner : attacker;
    }

    private static void tag(ServerPlayer player, @Nullable Entity opponent) {
        if (player.isCreative() || player.isSpectator()) {
            return;
        }
        long now = player.server.overworld().getGameTime();
        Combat combat = COMBAT.computeIfAbsent(player.getUUID(), id -> new Combat());
        combat.until = now + COMBAT_TICKS;
        if (opponent != null) {
            combat.pvpUntil = now + COMBAT_TICKS;
            combat.lastOpponent = opponent.getUUID();
        }
        setState(player, true);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (COMBAT.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        long now = server.overworld().getGameTime();
        for (Iterator<Map.Entry<UUID, Combat>> it = COMBAT.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Combat> entry = it.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || entry.getValue().until <= now || player.isCreative() || player.isSpectator()) {
                it.remove();
                if (player != null) {
                    setState(player, false);
                }
            }
        }
    }

    // A morte acaba com o combate (o jogador renascido já vem sem o modificador)
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && COMBAT.remove(player.getUUID()) != null) {
            setState(player, false);
        }
    }

    // ===== Combat log =====

    // LOWEST: depois de todo o resto que roda ao sair (o Poltergeist já saiu do corpo, o Sculk Demon do chão, o
    // PlayerRevive já matou quem estava caído). Ainda antes de o jogador ser salvo, então ele volta morto.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Combat combat = COMBAT.remove(player.getUUID());
        if (combat == null || combat.pvpUntil <= player.server.overworld().getGameTime() || player.isDeadOrDying()
                || player.isCreative() || player.isSpectator() || Psychosis.isInPsychosis(player)) {
            return;
        }
        combatLog(player, combat.lastOpponent);
    }

    // Morre de vez na hora. A mensagem de morte é a do combat log (com o último adversário, que leva a kill), mesmo
    // quando a morte em si vai pelo tipo de dano do PlayerRevive, para ele não deixar o jogador caído.
    private static void combatLog(ServerPlayer player, @Nullable UUID lastOpponent) {
        DamageSource source = new DamageSource(player.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(COMBAT_LOG));
        ServerPlayer opponent = lastOpponent == null ? null : player.server.getPlayerList().getPlayer(lastOpponent);
        if (opponent != null) {
            player.setLastHurtByPlayer(opponent);
        }
        DriSMP.LOGGER.info("[DriSMP] {} saiu do jogo em combate em {} {}", player.getGameProfile().getName(),
                player.level().dimension().location(), player.blockPosition().toShortString());
        player.getCombatTracker().recordDamage(source, player.getHealth());
        player.setHealth(0.0f);
        DamageSource death = PlayerReviveCompat.bledToDeath(player.level())
                .<DamageSource>map(type -> new DamageSource(type))
                .orElse(source);
        CombatLogRestore.recordCorpse(player, () -> player.die(death));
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
