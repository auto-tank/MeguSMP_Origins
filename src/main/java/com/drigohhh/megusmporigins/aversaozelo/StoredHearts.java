package com.drigohhh.megusmporigins.aversaozelo;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.aversaozelo.AversaoZeloRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Vector3f;

// Os corações roubados pela Aversão e a sede de sangue dela.
// - O estoque fica em pontos de vida (2 = 1 coração) no valor base do atributo megusmp_origins:stored_hearts (sincronizado: a
//   barra vermelha acima da fome, AversionZealClient). O limite é a vida máxima do próprio usuário (com 10 corações,
//   guarda até 10); o que passar disso se perde. Zera ao morrer. Quem gasta é o Zelo (ChainEntity).
// - Sede de sangue: cada tick jogado com a origem conta (THIRST_TICKS, salvo e mantido ao morrer); drenar qualquer
//   coração zera a conta (feed). Passando de 1 dia de Minecraft (24000 ticks, 20 min de jogo), a Aversão ataca o
//   próprio dono: 1 coração a cada 2s, com batidas de coração e correntes. Esse dano nunca deixa menos de meio coração.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class StoredHearts {
    public static final long THIRST_AFTER_TICKS = 24000L;
    private static final int BITE_INTERVAL = 40;
    private static final float BITE_DAMAGE = 2.0f;
    // A sede nunca deixa o dono com menos que isso (meio coração)
    private static final float BITE_FLOOR = 1.0f;
    private static final DustParticleOptions BLOOD = new DustParticleOptions(new Vector3f(0.55f, 0.03f, 0.08f), 1.0f);

    private StoredHearts() {}

    // ===== O estoque (vale nos dois lados: o atributo é sincronizado) =====

    public static double stored(Player player) {
        return player.getAttributeBaseValue(AversaoZeloRegistry.STORED_HEARTS);
    }

    public static double limit(Player player) {
        return player.getMaxHealth();
    }

    private static void set(ServerPlayer player, double value) {
        AttributeInstance instance = player.getAttribute(AversaoZeloRegistry.STORED_HEARTS);
        if (instance != null) {
            double clamped = Math.clamp(value, 0.0, limit(player));
            if (instance.getBaseValue() != clamped) {
                instance.setBaseValue(clamped);
            }
        }
    }

    // Guarda o que couber e devolve quanto foi guardado
    public static double add(ServerPlayer player, double amount) {
        double before = stored(player);
        set(player, before + amount);
        return stored(player) - before;
    }

    // Gasta até max e devolve quanto foi gasto
    public static double spend(ServerPlayer player, double max) {
        double spent = Math.min(max, stored(player));
        set(player, stored(player) - spent);
        return spent;
    }

    // "3 ❤", "2,5 ❤" (pontos de vida em corações)
    public static String formatHearts(double health) {
        return formatNumber(health / 2.0) + " ❤";
    }

    // Com uma casa decimal só quando precisa, e vírgula
    public static String formatNumber(double value) {
        double rounded = Math.round(value * 10.0) / 10.0;
        if (Math.abs(rounded - Math.rint(rounded)) < 1.0E-6) {
            return Long.toString(Math.round(rounded));
        }
        return Double.toString(rounded).replace('.', ',');
    }

    // ===== A sede de sangue =====

    public static boolean isThirsty(ServerPlayer player) {
        return player.getData(AversaoZeloRegistry.THIRST_TICKS) >= THIRST_AFTER_TICKS;
    }

    // A Aversão drenou alguém: a conta zera (e a sede passa)
    public static void feed(ServerPlayer player) {
        if (isThirsty(player)) {
            player.displayClientMessage(Component.literal("A Aversão se saciou").withStyle(ChatFormatting.GRAY), true);
        }
        player.setData(AversaoZeloRegistry.THIRST_TICKS, 0L);
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !AversionZeal.isAversaoZelo(player)) {
            return;
        }
        // A vida máxima pode cair (um efeito acabou): o estoque acompanha
        if (stored(player) > limit(player)) {
            set(player, limit(player));
        }
        if (!player.isAlive() || player.isSpectator()) {
            return;
        }
        // Evoluído: enquanto a Apatia estiver em alguém (o Parasitismo), a Aversão não tem sede
        if (Parasitism.hasActiveInfected(player)) {
            return;
        }
        long ticks = player.getData(AversaoZeloRegistry.THIRST_TICKS) + 1;
        player.setData(AversaoZeloRegistry.THIRST_TICKS, ticks);
        if (ticks == THIRST_AFTER_TICKS) {
            player.displayClientMessage(Component.literal("A Aversão tem sede de sangue...")
                    .withStyle(ChatFormatting.DARK_RED), true);
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_BREAK,
                    SoundSource.PLAYERS, 1.2f, 0.5f);
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_HEARTBEAT,
                    SoundSource.PLAYERS, 1.5f, 0.7f);
        }
        if (ticks >= THIRST_AFTER_TICKS && (ticks - THIRST_AFTER_TICKS) % BITE_INTERVAL == BITE_INTERVAL - 1) {
            bite(player);
        }
    }

    // A Aversão ataca o dono: 1 coração, sem passar de meio coração de vida
    private static void bite(ServerPlayer player) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_HEARTBEAT,
                SoundSource.PLAYERS, 1.2f, 0.8f);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_HIT,
                SoundSource.PLAYERS, 1.0f, 0.6f);
        player.serverLevel().sendParticles(BLOOD, player.getX(), player.getY(0.6), player.getZ(), 8, 0.3, 0.4, 0.3, 0.0);
        float amount = Math.min(BITE_DAMAGE, player.getHealth() - BITE_FLOOR);
        if (amount <= 0.0f || player.getAbilities().invulnerable) {
            return;
        }
        player.hurt(new DamageSource(player.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(AversaoZeloRegistry.AVERSION_THIRST)), amount);
    }

    // O valor base dos atributos passa para o jogador que renasce: o estoque zera na morte
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (event.isWasDeath() && event.getEntity() instanceof ServerPlayer player) {
            set(player, 0.0);
        }
    }
}
