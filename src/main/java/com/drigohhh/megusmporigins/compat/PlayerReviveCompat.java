package com.drigohhh.megusmporigins.compat;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.level.Level;

import java.lang.reflect.Method;
import java.util.Optional;

// O PlayerRevive (sem depender do mod): no lugar de morrer, o jogador fica caído esperando alguém reanimá-lo (ele cancela
// a morte com prioridade HIGHEST, depois dos nossos handlers HIGHEST, que são registrados antes). Ele sempre deixa
// morrer de vez quem morre pelo tipo de dano dele (playerrevive:bled_to_death), sem config nenhuma: as mortes de verdade
// das origens, que não podem virar "caído" (o espírito do Phantom Fantasia, o Pinóquio), usam isso.
public final class PlayerReviveCompat {
    public static final ResourceKey<DamageType> BLED_TO_DEATH =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("playerrevive", "bled_to_death"));

    // PlayerReviveServer.isBleeding(Player), achado uma vez por reflexão (null: o mod não está instalado)
    private static Method isBleeding;
    private static boolean lookedUp;

    private PlayerReviveCompat() {}

    // Caído esperando alguém reanimá-lo (só no servidor; sem o PlayerRevive, nunca)
    public static boolean isDowned(Player player) {
        if (player.level().isClientSide) {
            return false;
        }
        if (!lookedUp) {
            lookedUp = true;
            try {
                isBleeding = Class.forName("team.creative.playerrevive.server.PlayerReviveServer")
                        .getMethod("isBleeding", Player.class);
            } catch (ReflectiveOperationException | LinkageError e) {
                isBleeding = null;
            }
        }
        if (isBleeding == null) {
            return false;
        }
        try {
            return (boolean) isBleeding.invoke(null, player);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    // O tipo de dano dele, se ele estiver instalado
    public static Optional<Holder.Reference<DamageType>> bledToDeath(Level level) {
        return level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolder(BLED_TO_DEATH);
    }

    // Com ele instalado, essa morte deixaria o jogador caído (só o tipo dele passa direto)
    public static boolean wouldDown(ServerPlayer player, DamageSource source) {
        return !source.is(BLED_TO_DEATH) && bledToDeath(player.level()).isPresent();
    }

    // Morre de vez agora, pelo tipo de dano dele, com o mesmo culpado. A mensagem de morte continua a do golpe de verdade
    // (o vanilla a tira do registro de combate, não do tipo). Para chamar de dentro de uma morte que acabou de ser
    // cancelada; sem o PlayerRevive não faz nada.
    public static void dieForGood(ServerPlayer player, DamageSource source) {
        bledToDeath(player.level()).ifPresent(type ->
                player.die(new DamageSource(type, source.getDirectEntity(), source.getEntity())));
    }

    // Mata de vez agora, sem passar pelo cálculo de dano (nada segura: armadura, totem, efeitos), com a mensagem de morte
    // de source; com o PlayerRevive instalado, morre pelo tipo de dano dele, que não deixa caído (o combat log, a fruta
    // de outro Deus)
    public static void killNow(ServerPlayer player, DamageSource source) {
        player.getCombatTracker().recordDamage(source, player.getHealth());
        player.setHealth(0.0f);
        player.die(bledToDeath(player.level()).<DamageSource>map(type -> new DamageSource(type)).orElse(source));
    }
}
