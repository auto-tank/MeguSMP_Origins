package com.drigohhh.megusmporigins.particula;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.biome.Biome;

// A praia dos mortos da Repatriação: uma área da mesma dimensão dos backrooms (megusmp_origins:backrooms, ver Psychosis), em
// volta de X 1500, Z 0, com o bioma The Seam. Os biomas da dimensão vêm em quadrados de 512 blocos (o gerador em
// data/megusmp_origins/dimension/backrooms.json): The Seam vai de X 1024 a 2047 e de Z -512 a 511; em volta do mapa dos
// backrooms (X e Z de -512 a 511) fica o bioma The Backrooms. O mapa da praia é montado pelo BackroomsMap, centrado na
// chegada e com o fundo em y = -64. The Seam tem
// as cores de água do oceano quente e a música de debaixo d'água (tag minecraft:plays_underwater_music).
public final class TheSeam {
    public static final ResourceKey<Biome> BIOME =
            ResourceKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "the_seam"));
    // Onde se chega (em pé no primeiro chão de baixo para cima nessa coluna)
    public static final int ARRIVAL_X = 1500;
    public static final int ARRIVAL_Z = 0;

    private TheSeam() {}

    // Vale nos dois lados
    public static boolean isIn(Entity entity) {
        return entity.level().getBiome(entity.blockPosition()).is(BIOME);
    }
}
