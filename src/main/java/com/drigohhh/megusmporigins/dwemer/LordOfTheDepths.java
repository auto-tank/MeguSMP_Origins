package com.drigohhh.megusmporigins.dwemer;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.dwemer.DwemerRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

// Senhor das Profundezas: dentro de uma caverna o Dwemer tem Visão Noturna.
// Conta como caverna (sempre olhando a posição dos olhos e sem ver o céu):
// - um bioma da tag megusmp_origins:dwemer_cave_biomes (Cavernas Exuberantes, de Espeleotemas, Escuridão Profunda e os
//   subterrâneos de outros mods), ou
// - num mundo com céu, ter pelo menos 5 blocos sólidos de terreno acima (a água não conta, então o fundo do mar não
//   vale) e quase nenhuma luz do céu chegando: perto da boca da caverna ou num desfiladeiro aberto ainda não vale.
// O Nether e o End não têm céu, então lá só valem os biomas da tag.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class LordOfTheDepths {
    private static final int CHECK_INTERVAL = 20;
    // A Visão Noturna pisca nos últimos 10s; renovada a cada 1s, a de 15s nunca chega lá
    private static final int VISION_TICKS = 20 * 15;
    private static final int MIN_COVER = 5;
    // Luz do céu (0 a 15) máxima nos olhos: a luz que entra pela boca da caverna cai 1 por bloco
    private static final int MAX_SKY_LIGHT = 7;

    // Quem está com a Visão Noturna desta passiva (só no servidor)
    private static final Set<UUID> GRANTED = new HashSet<>();

    private LordOfTheDepths() {}

    public static boolean hasLordOfTheDepths(Player player) {
        return player.getAttributeValue(DwemerRegistry.LORD_OF_THE_DEPTHS) > 0;
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % CHECK_INTERVAL != 0) {
            return;
        }
        UUID id = player.getUUID();
        if (hasLordOfTheDepths(player) && !player.isSpectator() && isInCave(player)) {
            MobEffectInstance current = player.getEffect(MobEffects.NIGHT_VISION);
            // Uma Visão Noturna mais longa (de poção) fica como está
            if (current == null || (!current.isInfiniteDuration() && current.getDuration() <= VISION_TICKS)) {
                player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, VISION_TICKS, 0, false, false, true));
            }
            GRANTED.add(id);
        } else if (GRANTED.remove(id)) {
            removeVision(player);
        }
    }

    // Saiu da caverna: tira só a Visão Noturna desta passiva, não a de uma poção
    private static void removeVision(ServerPlayer player) {
        MobEffectInstance current = player.getEffect(MobEffects.NIGHT_VISION);
        if (current != null && !current.isInfiniteDuration() && !current.isVisible()
                && current.getDuration() <= VISION_TICKS) {
            player.removeEffect(MobEffects.NIGHT_VISION);
        }
    }

    // Também usado pela Encrid: o Filho das Profundezas (na caverna) e os Olhos de Quartzo (ao contrário: a noite fora de
    // caverna)
    public static boolean isInCave(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BlockPos eyes = BlockPos.containing(player.getEyePosition());
        if (level.canSeeSky(eyes)) {
            return false;
        }
        if (level.getBiome(eyes).is(DwemerRegistry.CAVE_BIOMES)) {
            return true;
        }
        if (!level.dimensionType().hasSkyLight()) {
            return false;
        }
        int cover = level.getHeight(Heightmap.Types.OCEAN_FLOOR, eyes.getX(), eyes.getZ()) - eyes.getY();
        return cover >= MIN_COVER && level.getBrightness(LightLayer.SKY, eyes) <= MAX_SKY_LIGHT;
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        GRANTED.remove(event.getEntity().getUUID());
    }
}
