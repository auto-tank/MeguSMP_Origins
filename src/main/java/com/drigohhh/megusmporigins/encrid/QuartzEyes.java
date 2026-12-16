package com.drigohhh.megusmporigins.encrid;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.dwemer.LordOfTheDepths;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

// Olhos de Quartzo, os dois lados do dia (tudo aqui, e não em condições do NeoOrigins, para as regras ficarem sob o
// nosso controle). Olhado a cada 1s, como a caverna do Filho das Profundezas.
// - Sob o sol: de dia (antes das 12000), sem chuva, com os olhos vendo o céu (luz do céu cheia na altura dos olhos),
//   fora da água e com nada na cabeça (qualquer item no slot da cabeça faz sombra). Aí a Encrid tem Fraqueza I e Fadiga
//   de Mineração I e leva 15% a mais de dano de fogo e lava (a tag minecraft:is_fire). Vale também no criativo (lá os
//   efeitos não atrapalham, e assim dá para ver a passiva funcionando); só o espectador fica de fora.
// - À noite (das 12000 em diante), fora de caverna: Visão Noturna e Velocidade I. Fora de caverna é o detector de
//   caverna do Senhor das Profundezas do Dwemer ao contrário, então vale a céu aberto, embaixo de árvore e dentro de
//   casa; numa caverna, não.
// Os dois só valem num mundo com dia e noite (no Nether e no End o tempo é parado). Os efeitos são os escondidos de 15s
// renovados de EncridVision: ao sair do sol (ou da noite), sai só o que veio daqui, não o de uma poção. A Visão Noturna
// não pisca e não briga com a da Ecolocalização Sísmica.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class QuartzEyes {
    private static final int CHECK_INTERVAL = 20;
    private static final long NIGHT_START = 12000L;
    private static final float SUN_FIRE_MULTIPLIER = 1.15f;

    // Quem está com os efeitos do sol e da noite (só no servidor)
    private static final Set<UUID> IN_SUN = new HashSet<>();
    private static final Set<UUID> NIGHT = new HashSet<>();

    private QuartzEyes() {}

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % CHECK_INTERVAL != 0) {
            return;
        }
        UUID id = player.getUUID();
        boolean encrid = SeismicEcholocation.isEncrid(player) && !player.isSpectator();

        if (encrid && isInSun(player)) {
            EncridVision.renew(player, MobEffects.WEAKNESS);
            EncridVision.renew(player, MobEffects.DIG_SLOWDOWN);
            IN_SUN.add(id);
        } else if (IN_SUN.remove(id)) {
            EncridVision.removeOurs(player, MobEffects.WEAKNESS);
            EncridVision.removeOurs(player, MobEffects.DIG_SLOWDOWN);
        }

        if (encrid && isSurfaceNight(player)) {
            EncridVision.grant(player, EncridVision.Source.NIGHT);
            EncridVision.renew(player, MobEffects.MOVEMENT_SPEED);
            NIGHT.add(id);
        } else if (NIGHT.remove(id)) {
            EncridVision.release(player, EncridVision.Source.NIGHT);
            EncridVision.removeOurs(player, MobEffects.MOVEMENT_SPEED);
        }
    }

    // O corpo ressecado pelo sol: +15% de dano de fogo e lava, na hora do golpe (antes da armadura)
    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getSource().is(DamageTypeTags.IS_FIRE)
                && SeismicEcholocation.isEncrid(player) && !player.isSpectator() && isInSun(player)) {
            event.setAmount(event.getAmount() * SUN_FIRE_MULTIPLIER);
        }
    }

    private static boolean isInSun(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        if (!hasDayCycle(level) || isNight(level) || level.isRaining() || player.isInWater()
                || !player.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) {
            return false;
        }
        return level.canSeeSky(BlockPos.containing(player.getEyePosition()));
    }

    private static boolean isSurfaceNight(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        return hasDayCycle(level) && isNight(level) && !LordOfTheDepths.isInCave(player);
    }

    private static boolean hasDayCycle(ServerLevel level) {
        return !level.dimensionType().hasFixedTime() && level.dimensionType().hasSkyLight();
    }

    private static boolean isNight(ServerLevel level) {
        return level.getDayTime() % 24000L >= NIGHT_START;
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        IN_SUN.remove(event.getEntity().getUUID());
        NIGHT.remove(event.getEntity().getUUID());
    }
}
