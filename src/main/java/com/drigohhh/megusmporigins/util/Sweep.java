package com.drigohhh.megusmporigins.util;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.entity.player.SweepAttackEvent;

import java.util.Map;
import java.util.UUID;

// O golpe em área das armas inatas é o das espadas do vanilla: quem está em volta do alvo leva só o dano da varredura, e
// não outro golpe inteiro. O jogo não diz quem foi só varrido (o dano chega igual, no mesmo tick), e o que as armas do
// Weapon Master fazem ao acertar não pode se repetir em cada um: um golpe no meio de cinco mobs encheria o Vaultbreaker e
// daria o dano guardado no Severing Requiem a todos.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Sweep {
    // O alvo do último golpe em área de cada um
    private record Blow(int targetId, long gameTime) {}

    private static final Map<UUID, Blow> BLOWS = PlayerMemory.untilLogout();

    private Sweep() {}

    // Antes do dano do golpe. LOWEST: outros mods podem ligar ou desligar o golpe em área
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onSweep(SweepAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (event.isSweeping()) {
            Entity target = event.getTarget() instanceof PartEntity<?> part ? part.getParent() : event.getTarget();
            BLOWS.put(player.getUUID(), new Blow(target.getId(), player.level().getGameTime()));
        } else {
            BLOWS.remove(player.getUUID());
        }
    }

    // Este dano é a varredura de um golpe dado em outro
    public static boolean isSwept(ServerPlayer attacker, LivingEntity victim, DamageSource source) {
        if (!source.is(DamageTypes.PLAYER_ATTACK) || source.getDirectEntity() != attacker) {
            return false;
        }
        Blow blow = BLOWS.get(attacker.getUUID());
        return blow != null && blow.gameTime() == attacker.level().getGameTime() && blow.targetId() != victim.getId();
    }
}
