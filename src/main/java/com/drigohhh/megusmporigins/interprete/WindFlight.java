package com.drigohhh.megusmporigins.interprete;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.interprete.InterpreteRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.event.entity.player.PlayerFlyableFallEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// Ascensão: o Intérprete dos Ventos voa como no criativo (pular duas vezes liga e desliga) enquanto tiver fôlego.
// - O voo é o atributo neoforge:creative_flight, que o próprio NeoForge usa no lugar do mayfly do vanilla: um
//   modificador temporário do MeguSMP Origins (não fica salvo) enquanto ele tem a origem e ar sobrando. Sem ar, o modificador sai
//   e o voo cai na hora (o NeoForge também derruba quem voa sem poder).
// - Voar gasta a barra de ar como estar submerso (LivingBreatheEvent: a Respiração no capacete ajuda como debaixo
//   d'água). No ar ou caindo ela não se recupera; com ar zerado ninguém se afoga fora d'água (o gasto para no 0).
//   Isso roda nos dois lados, para as bolhas do cliente baterem com as do servidor.
// - Quem pode voar não leva dano de queda no vanilla. Aqui a queda é refeita sem o voo (onFlyableFall), então ele leva
//   dano normal ao cair, inclusive em cima de um líquido (Intermédio) e com a Queda podendo anular.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class WindFlight {
    private static final ResourceLocation FLIGHT_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "wind_interpreter_flight");

    // A queda refeita passa de novo pelo Player.causeFallDamage: isso evita que ela chame a si mesma
    private static boolean refalling;

    private WindFlight() {}

    public static boolean isInterpreter(Player player) {
        return player.getAttributeValue(InterpreteRegistry.WIND_INTERPRETER) >= 1;
    }

    // No ar ou caindo: fora do chão, de líquidos, de escadas e trepadeiras, e sem estar montado
    public static boolean airborne(Player player) {
        return !player.onGround() && !player.isInWater() && !player.isInLava() && !player.onClimbable()
                && !player.isPassenger();
    }

    // No criativo e no espectador o voo é o do vanilla
    private static boolean canFly(Player player) {
        return isInterpreter(player) && !player.isCreative() && !player.isSpectator() && player.getAirSupply() > 0;
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        AttributeInstance flight = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        if (flight == null) {
            return;
        }
        // Quem anda é o cliente, que zera a queda enquanto voa; o servidor só vê as posições e soma a descida do voo
        // no fallDistance. Sem isso, pousar voando (ou parar de voar no ar) daria dano da altura descida voando.
        // Direto no campo: o resetFallDistance do ServerPlayer dispararia o critério de queda a cada tick.
        if (player.getAbilities().flying && flight.hasModifier(FLIGHT_ID) && player.fallDistance > 0.0f) {
            player.fallDistance = 0.0f;
        }
        boolean can = canFly(player);
        if (can == flight.hasModifier(FLIGHT_ID)) {
            return;
        }
        if (can) {
            flight.addOrUpdateTransientModifier(new AttributeModifier(FLIGHT_ID, 1.0, AttributeModifier.Operation.ADD_VALUE));
            return;
        }
        flight.removeModifier(FLIGHT_ID);
        if (player.getAbilities().flying && !player.mayFly()) {
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
            if (isInterpreter(player) && player.getAirSupply() <= 0) {
                player.displayClientMessage(Component.literal("Sem fôlego: o vento te solta")
                        .withStyle(ChatFormatting.AQUA), true);
                player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_INHALE,
                        SoundSource.PLAYERS, 0.8f, 0.6f);
            }
        }
    }

    // Nos dois lados (o cliente calcula as próprias bolhas)
    @SubscribeEvent
    public static void onBreathe(LivingBreatheEvent event) {
        // Debaixo d'água (não consegue respirar) fica com o vanilla
        if (!(event.getEntity() instanceof Player player) || !event.canBreathe() || !isInterpreter(player)
                || player.isCreative() || player.isSpectator()) {
            return;
        }
        boolean flying = player.getAbilities().flying;
        if (flying && player.getAirSupply() > 0) {
            // Gasta como submerso: 1 por tick, ou às vezes 0 com Respiração
            event.setCanBreathe(false);
        } else if (flying || airborne(player)) {
            event.setRefillAirAmount(0);
        }
    }

    // Vanilla: quem pode voar não leva dano de queda (Player.causeFallDamage só dispara este evento). Se quem dá o voo
    // é o MeguSMP Origins, a queda é refeita sem ele (ver fall), e o resto segue o vanilla (LivingFallEvent, som, Peso Pena...).
    @SubscribeEvent
    public static void onFlyableFall(PlayerFlyableFallEvent event) {
        if (refalling || !(event.getEntity() instanceof ServerPlayer player) || player.getAbilities().mayfly) {
            return;
        }
        AttributeInstance flight = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        AttributeModifier ours = flight == null ? null : flight.getModifier(FLIGHT_ID);
        if (ours == null) {
            return;
        }
        flight.removeModifier(FLIGHT_ID);
        try {
            // Se outro mod também dá voo, a queda continua sem dano, como no vanilla
            if (!player.mayFly()) {
                refalling = true;
                fall(player, event.getDistance());
            }
        } finally {
            refalling = false;
            flight.addOrUpdateTransientModifier(ours);
        }
    }

    // A batida no chão: o bloco em que ele caiu refaz a queda, agora sem o voo, do mesmo jeito que o vanilla chama
    // (ServerPlayer.doCheckFallDamage: o bloco de getOnPosLegacy, com o fallDistance que ainda não foi zerado). Assim
    // vale a regra de cada bloco, inclusive os de outros mods que amortecem ou aumentam a queda (feno, slime, cama,
    // estalagmite...): o evento não serve para isso, porque o NeoForge repete a distância no lugar do multiplicador.
    // O que o bloco faz além do dano roda duas vezes (a primeira foi com o voo): no vanilla isso só dá mais uma chance
    // de quebrar ovo de tartaruga e repete o som da neve fofa. Montado (a queda veio do animal) ou se outro mod chamou
    // a queda direto, não há bloco a perguntar: dano normal com a distância do evento.
    // Também usado pelo voo da Minhoca Cósmica (WormFlight).
    public static void fall(ServerPlayer player, float distance) {
        if (player.onGround() && !player.isPassenger() && player.fallDistance > 0.0f) {
            BlockPos pos = player.getOnPosLegacy();
            BlockState landedOn = player.level().getBlockState(pos);
            landedOn.getBlock().fallOn(player.level(), landedOn, pos, player, player.fallDistance);
        } else {
            player.causeFallDamage(distance, 1.0f, player.damageSources().fall());
        }
    }
}
