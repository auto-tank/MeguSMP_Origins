package com.drigohhh.megusmporigins.superiorum;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.compat.PlayerReviveCompat;
import com.drigohhh.megusmporigins.fragmentodragao.DragonFragment;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.superiorum.SuperiorUmRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

// O que as skills e passivas do Superior Um (a Lua Superior Um, o Kokushibo) dividem: a marca da origem, o dia e a noite,
// os tipos de dano, quem pode ser atingido e as cores.
// Dia e noite (phaseOf), nos dois lados:
// - o End é sempre noite (é lá que ela vive);
// - nas dimensões com sol (a Superfície e as de outros mods com ciclo de dia), noite entre 13000 e 23000 do relógio do
//   dia, e dia no resto;
// - o Nether e as outras dimensões de tempo parado são neutras: nem as penalidades do dia, nem os buffs da noite, nem as
//   skills que só funcionam à noite.
public final class SuperiorUm {
    public static final ResourceKey<DamageType> OUROBOROS_DAMAGE = damageKey("ouroboros");
    public static final ResourceKey<DamageType> CRESCENT_MOON_DAMAGE = damageKey("crescent_moon");

    // Os blocos que a Lua Crescente do Céu corta: madeira de construção, vidro e pedregulho
    public static final TagKey<Block> CRESCENT_MOON_BREAKABLE =
            BlockTags.create(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "crescent_moon_breakable"));
    // A única comida dela: carne crua (a tag comum, que inclui as de outros mods)
    public static final TagKey<Item> RAW_MEAT = ItemTags.create(ResourceLocation.fromNamespaceAndPath("c", "foods/raw_meat"));

    public static final long NIGHT_START = 13000L;
    public static final long NIGHT_END = 23000L;

    // O sangue, o carmesim da espada, o dourado dos olhos, o lilás dos cortes da Respiração da Lua e o azul-claro das luas
    public static final DustParticleOptions BLOOD_DUST = new DustParticleOptions(new Vector3f(0.5f, 0.0f, 0.04f), 1.5f);
    public static final DustParticleOptions CRIMSON_DUST = new DustParticleOptions(new Vector3f(0.86f, 0.08f, 0.16f), 1.0f);
    public static final DustParticleOptions GOLD_DUST = new DustParticleOptions(new Vector3f(1.0f, 0.78f, 0.24f), 0.9f);
    public static final DustParticleOptions LILAC_DUST = new DustParticleOptions(new Vector3f(0.66f, 0.42f, 1.0f), 1.2f);
    public static final DustParticleOptions MOON_DUST = new DustParticleOptions(new Vector3f(0.76f, 0.9f, 1.0f), 1.0f);

    public enum Phase { DAY, NIGHT, NEUTRAL }

    private SuperiorUm() {}

    private static ResourceKey<DamageType> damageKey(String name) {
        return ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, name));
    }

    // Vale nos dois lados: o atributo é sincronizado
    public static boolean isSuperiorUm(Player player) {
        return player.getAttributeValue(SuperiorUmRegistry.SUPERIOR_UM) > 0;
    }

    // ===== Dia e noite =====

    public static Phase phaseOf(Level level) {
        if (level.dimension() == Level.END) {
            return Phase.NIGHT;
        }
        DimensionType type = level.dimensionType();
        if (type.hasFixedTime() || !type.hasSkyLight()) {
            return Phase.NEUTRAL;
        }
        long time = Math.floorMod(level.getDayTime(), 24000L);
        return time >= NIGHT_START && time < NIGHT_END ? Phase.NIGHT : Phase.DAY;
    }

    public static boolean isNight(Level level) {
        return phaseOf(level) == Phase.NIGHT;
    }

    // As skills que só funcionam à noite: avisa por que não deu e devolve true
    public static boolean refuseUnlessNight(ServerPlayer player, String skillName) {
        Phase phase = phaseOf(player.level());
        if (phase == Phase.NIGHT) {
            return false;
        }
        player.displayClientMessage(Component.translatable(phase == Phase.DAY
                        ? "message.megusmp_origins.superior_um.day" : "message.megusmp_origins.superior_um.no_moon", skillName)
                .withStyle(ChatFormatting.DARK_RED), true);
        return true;
    }

    // ===== Quem usa e quem é atingido =====

    // Pode usar uma skill agora (vivo, de pé, fora do espectador)
    public static boolean canAct(ServerPlayer player) {
        return !player.isSpectator() && player.isAlive() && !PlayerReviveCompat.isDowned(player);
    }

    // Quem as skills de dano dela podem acertar: os aliados (FTB Teams) também. Ficam de fora ela, os bichos e invocações
    // dela, os suportes de armadura e quem não pode levar dano dela
    public static boolean isFoe(ServerPlayer player, Entity entity) {
        return entity instanceof LivingEntity living && MediadorAllies.isHarmable(player, living);
    }

    public static DamageSource damage(ServerPlayer player, ResourceKey<DamageType> type) {
        return DragonFragment.damage(player.level(), type, player, player);
    }

    public static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
    }
}
