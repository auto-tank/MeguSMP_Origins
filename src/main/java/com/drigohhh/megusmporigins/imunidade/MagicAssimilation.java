package com.drigohhh.megusmporigins.imunidade;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.combat.InCombat;
import com.drigohhh.megusmporigins.registry.imunidade.ImunidadeRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

// Assimilação de Magias (power megusmp_origins:aversao_e_zelo/assimilacao_de_magias, no Aversão e Zelo Evoluído; serve
// para qualquer origin que der o atributo megusmp_origins:magic_assimilation): o dano mágico das spells (a tag
// megusmp_origins:dano_magico), já com o corte de 50% da resistência mágica, é anulado como na Anulação Mágica (o golpe
// ainda pisca, empurra e dá os frames de invencibilidade) e vira a mesma quantidade em corações de absorção.
// - Teto: no máximo 40 de absorção (20 corações) vindos da passiva ao mesmo tempo; passou disso o dano é anulado, mas
//   não vira mais coração. O que for gasto pode ser reposto por novas magias.
// - As spells dele mesmo não contam (levam o dano normal, com o corte de 50%).
// - Os corações ficam até ele sair de combate (InCombat). O golpe convertido chega zerado, então é aqui que ele conta
//   para o combate. Se a fonte não põe em combate (sem dono, ou que não é jogador nem mob hostil), ficam 60s.
// - Frames de invencibilidade: igual ao vanilla, um golpe dentro deles só converte o que passar do golpe anterior.
// - A absorção extra vem de um modificador temporário no max_absorption (o vanilla corta a absorção que passa do
//   máximo). Quando a absorção é gasta, conta primeiro a das outras fontes (maçã dourada) e por último a da passiva.
//   Ao acabar, só a parte da passiva é tirada. Morrer ou sair do jogo também acaba (o modificador não é salvo, e ao
//   logar o vanilla corta a absorção que sobrar acima do máximo).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class MagicAssimilation {
    private static final float MAX_GRANTED = 40.0f;
    private static final int FALLBACK_TICKS = 60 * 20;
    private static final ResourceLocation MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "assimilacao_de_magias");

    // granted: absorção da passiva que ainda resta; fallbackUntil: até quando dura fora de combate (0 = só o combate);
    // lastAmount/lastTick: o último golpe convertido, para os frames de invencibilidade
    private static final class State {
        float granted;
        long fallbackUntil;
        float lastAmount;
        long lastTick = Long.MIN_VALUE;
    }

    // Só no servidor, pelo relógio do Overworld
    private static final Map<UUID, State> STATES = new HashMap<>();

    private MagicAssimilation() {}

    public static boolean assimilates(Player player) {
        return player.getAttributeValue(ImunidadeRegistry.MAGIC_ASSIMILATION) > 0.5;
    }

    // Chamado pelo MagicImmunity (LOWEST), com o dano mágico já cortado pela resistência; true = o dano foi anulado
    static boolean absorb(LivingIncomingDamageEvent event, Player target) {
        DamageSource source = event.getSource();
        if (!(target instanceof ServerPlayer player) || !assimilates(player) || source.getEntity() == player) {
            return false;
        }
        float amount = event.getAmount();
        event.setAmount(0.0f);
        if (amount <= 0.0f) {
            return true;
        }
        long now = player.server.overworld().getGameTime();
        State state = STATES.get(player.getUUID());
        // Dentro dos frames (os 10 primeiros ticks depois de um golpe), o vanilla só deixa passar o que excede o golpe
        // anterior; o golpe convertido chega zerado, então o último valor convertido fica guardado aqui
        boolean frames = player.invulnerableTime > 10 && !source.is(DamageTypeTags.BYPASSES_COOLDOWN);
        float gain = amount;
        if (frames && state != null && now - state.lastTick < 10) {
            if (amount <= state.lastAmount) {
                return true;
            }
            gain = amount - state.lastAmount;
        }
        if (state == null) {
            state = new State();
            STATES.put(player.getUUID(), state);
        }
        state.lastAmount = amount;
        state.lastTick = now;

        InCombat.hit(player, source);
        if (!InCombat.isInCombat(player)) {
            state.fallbackUntil = Math.max(state.fallbackUntil, now + FALLBACK_TICKS);
        }

        gain = Math.min(gain, MAX_GRANTED - state.granted);
        if (gain > 0.0f) {
            state.granted += gain;
            setModifier(player, state.granted);
            player.setAbsorptionAmount(player.getAbsorptionAmount() + gain);
        }
        return true;
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (STATES.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        long now = server.overworld().getGameTime();
        for (Iterator<Map.Entry<UUID, State>> it = STATES.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, State> entry = it.next();
            State state = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                it.remove();
                continue;
            }
            boolean ended = !assimilates(player) || (!InCombat.isInCombat(player) && now >= state.fallbackUntil);
            if (ended) {
                clear(player, state);
                it.remove();
                continue;
            }
            // A absorção gasta sai primeiro da das outras fontes, por último da passiva
            float remaining = Math.min(state.granted, player.getAbsorptionAmount());
            if (remaining < state.granted - 0.001f) {
                state.granted = remaining;
                setModifier(player, remaining);
            }
        }
    }

    // Tira só a parte da passiva: primeiro a absorção, depois o máximo
    private static void clear(ServerPlayer player, State state) {
        if (state.granted > 0.0f) {
            player.setAbsorptionAmount(Math.max(0.0f, player.getAbsorptionAmount() - state.granted));
        }
        setModifier(player, 0.0f);
    }

    private static void setModifier(ServerPlayer player, float amount) {
        AttributeInstance instance = player.getAttribute(Attributes.MAX_ABSORPTION);
        if (instance == null) {
            return;
        }
        instance.removeModifier(MODIFIER_ID);
        if (amount > 0.0f) {
            instance.addTransientModifier(new AttributeModifier(MODIFIER_ID, amount, AttributeModifier.Operation.ADD_VALUE));
        }
    }

    // A morte acaba com tudo: o jogador renascido já vem sem o modificador e sem absorção
    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !player.level().isClientSide) {
            STATES.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            State state = STATES.remove(player.getUUID());
            if (state != null) {
                clear(player, state);
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        STATES.clear();
    }
}
