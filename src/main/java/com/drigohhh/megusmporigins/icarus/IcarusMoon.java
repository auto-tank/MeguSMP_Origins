package com.drigohhh.megusmporigins.icarus;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.icarus.IcarusRegistry;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// A metade da lua de "O sol te conforta como o ventre de uma mãe" (a do sol continua no JSON do poder): à noite, no
// mundo normal, sem um teto em cima da cabeça, a Réplica de Ícarus fica com Fome I e Lentidão I. Vale com qualquer
// tempo (a lua ou a escuridão das nuvens) e não importa a luz em volta: só escapa dentro de casa (ou de qualquer coisa
// coberta, como uma caverna).
// Antes era o neoorigins:exposed_to_sky, que é o canSeeSky do Minecraft: ele olha a luz do céu no bloco, que o motor de
// luz pode errar perto de fontes de luz (lanternas). Aqui o teto é o heightmap: o bloco sólido mais alto da coluna
// (folhas não contam, como uma árvore não é uma casa) está acima da cabeça.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class IcarusMoon {
    private static final int CHECK_INTERVAL = 10;
    // Um pouco mais que o intervalo: o efeito não pisca entre uma checagem e outra
    private static final int EFFECT_TICKS = 30;
    private static final long NIGHT_START = 13000;
    private static final List<Holder<MobEffect>> EFFECTS = List.of(MobEffects.HUNGER, MobEffects.MOVEMENT_SLOWDOWN);

    // Só no servidor: quem está com os efeitos da lua agora
    private static final Set<UUID> AFFECTED = new HashSet<>();

    private IcarusMoon() {}

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % CHECK_INTERVAL != 0) {
            return;
        }
        if (underTheMoon(player)) {
            AFFECTED.add(player.getUUID());
            for (Holder<MobEffect> effect : EFFECTS) {
                player.addEffect(new MobEffectInstance(effect, EFFECT_TICKS, 0, false, false, true));
            }
        } else if (AFFECTED.remove(player.getUUID())) {
            // Saiu da lua: tira na hora só os nossos (nível I e curtos), não um efeito que veio de outro lugar
            for (Holder<MobEffect> effect : EFFECTS) {
                MobEffectInstance current = player.getEffect(effect);
                if (current != null && current.getAmplifier() == 0 && !current.isInfiniteDuration()
                        && current.getDuration() <= EFFECT_TICKS) {
                    player.removeEffect(effect);
                }
            }
        }
    }

    private static boolean underTheMoon(ServerPlayer player) {
        if (player.getAttributeValue(IcarusRegistry.METAL_WINGS) < 1 || player.isCreative() || player.isSpectator()
                || !player.isAlive()) {
            return false;
        }
        ServerLevel level = player.serverLevel();
        if (level.dimension() != Level.OVERWORLD || level.getDayTime() % 24000 < NIGHT_START) {
            return false;
        }
        return !hasRoof(level, player);
    }

    // O heightmap guarda, em cada coluna, o primeiro bloco livre acima do bloco sólido mais alto: se ele está acima do
    // bloco da cabeça, há algo cobrindo
    private static boolean hasRoof(ServerLevel level, ServerPlayer player) {
        int x = player.getBlockX();
        int z = player.getBlockZ();
        int head = Mth.floor(player.getEyeY());
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) > head;
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        AFFECTED.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        AFFECTED.clear();
    }
}
