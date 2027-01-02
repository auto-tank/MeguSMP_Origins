package com.drigohhh.megusmporigins.fragmentado;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.compat.PlayerReviveCompat;
import com.drigohhh.megusmporigins.item.fragmentado.ArayashikiItem;
import com.drigohhh.megusmporigins.phantomfantasia.Poltergeist;
import com.drigohhh.megusmporigins.registry.fragmentado.FragmentadoRegistry;
import com.drigohhh.megusmporigins.registry.phantomfantasia.PhantomFantasiaRegistry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

// Remendo de Alma (passiva 2 do Fragmentado): só num corpo tomado pela Errante (a versão física, com um toque, ou a de
// mob, segurando), derrubar um jogador recupera 3 corações e matar um mob, 1 coração e meio.
// - Jogador: conta quando ele cai pelo PlayerRevive (a morte que o PlayerRevive cancela para deixá-lo caído). A morte
//   de vez dele depois (sangrando até o fim, pelo tipo de dano do PlayerRevive) não conta de novo. Sem o PlayerRevive,
//   conta a morte normal. Quem tem a forma espectral (Fragmentado e Phantom Fantasia) nunca fica caído: conta só a
//   morte de verdade dele (a do espírito), e não o corpo dele morrendo no lugar.
// - Mob: só a morte confirmada (não cancelada por outro mod).
// LOWEST e recebendo as mortes canceladas: o PlayerRevive cancela a morte antes, com prioridade HIGHEST.
// No Evoluído, a kill com a Arayashiki não cura: recupera parte da Muga (Arayashiki.onKill). Com outra arma, cura igual.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class SoulMend {
    private static final float PLAYER_HEAL = 6.0f;
    private static final float MOB_HEAL = 3.0f;

    private SoulMend() {}

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer killer)
                || killer.getAttributeValue(FragmentadoRegistry.SOUL_MEND) <= 0
                || Poltergeist.body(killer) != PhantomFantasiaRegistry.BODY_MOB || killer.isDeadOrDying()) {
            return;
        }
        LivingEntity victim = event.getEntity();
        if (victim == killer) {
            return;
        }
        boolean blade = event.getSource().getWeaponItem() != null
                && event.getSource().getWeaponItem().getItem() instanceof ArayashikiItem;
        if (victim instanceof ServerPlayer player) {
            if (playerFell(player, event.getSource(), event.isCanceled())) {
                if (blade) {
                    Arayashiki.onKill(killer, true);
                } else {
                    killer.heal(PLAYER_HEAL);
                }
            }
        } else if (victim instanceof Mob && !event.isCanceled()) {
            if (blade) {
                Arayashiki.onKill(killer, false);
            } else {
                killer.heal(MOB_HEAL);
            }
        }
    }

    // Um jogador caiu por esta morte (também usado pelo Livro de Contas e pela Resiliência do Mercenário). canceled: se
    // a morte foi cancelada (o handler precisa de receiveCanceled)
    public static boolean playerFell(ServerPlayer victim, DamageSource source, boolean canceled) {
        if (SpectralForm.isFantasma(victim)) {
            return !canceled;
        }
        if (canceled) {
            // Cancelada pelo PlayerRevive: ele ficou caído
            return PlayerReviveCompat.wouldDown(victim, source);
        }
        // A morte de vez de quem já tinha caído (e já contou) vem pelo tipo de dano do PlayerRevive
        return !source.is(PlayerReviveCompat.BLED_TO_DEATH);
    }
}
