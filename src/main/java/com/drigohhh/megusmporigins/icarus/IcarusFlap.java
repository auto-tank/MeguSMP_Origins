package com.drigohhh.megusmporigins.icarus;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.network.IcarusFlapPayload;
import com.drigohhh.megusmporigins.registry.icarus.IcarusRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// O bater de asas da Réplica de Ícarus: planando com as asas de metal (Alcançar os céus? ativo), dois toques rápidos no
// pulo dão o impulso de um foguete (a mesma conta do FireworkRocketEntity com um foguete de duração 1), sem foguete, som
// nem faísca: só as asas batendo (client/IcarusFlapClient e client/MetalWingsLayer).
// - 3 cargas, que voltam uma de cada vez, 30s cada, no chão ou no ar. Gastar outra no meio não reinicia a que já está
//   carregando. Por isso basta guardar um número (FLAPS_FULL_AT): o gameTime em que as três estarão cheias. Cada uso o
//   empurra 30s para a frente.
// - O jogador se move no cliente: o cliente avisa os dois toques (IcarusFlapKeyPayload), o servidor confere, gasta a carga
//   e responde com o impulso (IcarusFlapPayload). Os dois lados aplicam thrust a cada tick, como o foguete.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class IcarusFlap {
    public static final int MAX_CHARGES = 3;
    public static final int CHARGE_TICKS = 30 * 20;
    // Entre um bater de asas e outro, para toques repetidos não gastarem duas cargas de uma vez
    private static final int MIN_INTERVAL = 10;

    // Só no servidor: quantos ticks de impulso faltam, o tick do último bater, o que o cliente já sabe das cargas e quantas
    // cheias ele tinha no último tick
    private static final Map<UUID, Integer> BOOST = new HashMap<>();
    private static final Map<UUID, Integer> LAST_FLAP = new HashMap<>();
    private static final Map<UUID, Long> SENT = new HashMap<>();
    private static final Map<UUID, Integer> LAST_CHARGES = new HashMap<>();

    private IcarusFlap() {}

    // ===== Vale nos dois lados =====

    // Planando com as asas abertas (o atributo é sincronizado)
    public static boolean canFlap(Player player) {
        return player.isFallFlying() && player.getAttributeValue(IcarusRegistry.METAL_WINGS) >= 2;
    }

    // Quantas cargas há, com a parte que já carregou da próxima (2,5 = duas cheias e a terceira pela metade)
    public static float charges(long fullAt, float now) {
        return MAX_CHARGES - Math.clamp((fullAt - now) / CHARGE_TICKS, 0.0f, (float) MAX_CHARGES);
    }

    // Um tick de impulso: a conta do foguete vanilla preso em quem plana
    public static void thrust(Player player) {
        if (!player.isFallFlying()) {
            return;
        }
        Vec3 look = player.getLookAngle();
        Vec3 motion = player.getDeltaMovement();
        player.setDeltaMovement(motion.add(
                look.x * 0.1 + (look.x * 1.5 - motion.x) * 0.5,
                look.y * 0.1 + (look.y * 1.5 - motion.y) * 0.5,
                look.z * 0.1 + (look.z * 1.5 - motion.z) * 0.5));
    }

    // ===== Servidor =====

    // Os dois toques no pulo
    public static void flap(ServerPlayer player) {
        if (!canFlap(player) || player.isDeadOrDying() || player.isSpectator()) {
            return;
        }
        Integer last = LAST_FLAP.get(player.getUUID());
        // Depois de renascer o tickCount recomeça: um último uso "no futuro" não conta
        if (last != null && player.tickCount >= last && player.tickCount - last < MIN_INTERVAL) {
            return;
        }
        long now = player.level().getGameTime();
        long fullAt = Math.max(now, player.getData(IcarusRegistry.FLAPS_FULL_AT));
        long untilNext = fullAt - now - (long) (MAX_CHARGES - 1) * CHARGE_TICKS;
        if (untilNext > 0) {
            player.displayClientMessage(Component.literal("Suas asas ainda recuperam a força: " + (untilNext + 19) / 20 + "s")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        fullAt += CHARGE_TICKS;
        player.setData(IcarusRegistry.FLAPS_FULL_AT, fullAt);
        LAST_FLAP.put(player.getUUID(), player.tickCount);
        // Quanto dura um foguete de duração 1; batendo de novo antes do fim, os tempos se somam
        int ticks = 21 + player.getRandom().nextInt(6) + player.getRandom().nextInt(7);
        BOOST.merge(player.getUUID(), ticks, Integer::sum);
        SENT.put(player.getUUID(), fullAt);
        IcarusFlapPayload.sendFlap(player, ticks, fullAt);
        // O deslocar de ar de asas grandes, com um fundo de metal
        play(player, SoundEvents.ENDER_DRAGON_FLAP, 1.0f, 0.75f);
        play(player, SoundEvents.PHANTOM_FLAP, 1.0f, 0.6f);
        play(player, SoundEvents.WIND_CHARGE_BURST.value(), 0.4f, 0.7f);
        play(player, SoundEvents.ARMOR_EQUIP_CHAIN.value(), 0.5f, 0.6f);
    }

    // Preso ao jogador: ele voa rápido demais para um som parado no lugar
    private static void play(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        player.level().playSound(null, player, sound, SoundSource.PLAYERS, volume, pitch);
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        UUID id = player.getUUID();
        Integer boost = BOOST.get(id);
        if (boost != null) {
            thrust(player);
            if (boost <= 1) {
                BOOST.remove(id);
            } else {
                BOOST.put(id, boost - 1);
            }
        }
        double wings = player.getAttributeValue(IcarusRegistry.METAL_WINGS);
        if (wings < 1) {
            SENT.remove(id);
            LAST_CHARGES.remove(id);
            return;
        }
        // O relógio do mundo pode ter voltado: as três nunca levam mais que 90s
        SkillClocks.clampStoredTime(player, IcarusRegistry.FLAPS_FULL_AT, (long) MAX_CHARGES * CHARGE_TICKS);
        long fullAt = player.getData(IcarusRegistry.FLAPS_FULL_AT);
        Long sent = SENT.get(id);
        if (sent == null || sent != fullAt) {
            SENT.put(id, fullAt);
            IcarusFlapPayload.sendCharges(player, fullAt);
        }
        // Uma carga voltou: só ele ouve, e só com as asas abertas
        long missing = Math.max(0L, fullAt - player.level().getGameTime());
        int charges = MAX_CHARGES - Mth.positiveCeilDiv((int) missing, CHARGE_TICKS);
        Integer before = LAST_CHARGES.put(id, charges);
        if (before != null && charges > before && wings >= 2) {
            player.playNotifySound(SoundEvents.ARMOR_EQUIP_ELYTRA.value(), SoundSource.PLAYERS, 0.6f, 1.5f);
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        BOOST.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        BOOST.remove(id);
        LAST_FLAP.remove(id);
        SENT.remove(id);
        LAST_CHARGES.remove(id);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        BOOST.clear();
        LAST_FLAP.clear();
        SENT.clear();
        LAST_CHARGES.clear();
    }
}
