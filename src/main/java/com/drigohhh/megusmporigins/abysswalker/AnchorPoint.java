package com.drigohhh.megusmporigins.abysswalker;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

// Âncora ativa de um Abysswalker (Rift Anchor): onde o bloco está e o gameTime em que ela se desfaz
public record AnchorPoint(ResourceKey<Level> dimension, BlockPos pos, long expiresAt) {
    public static final Codec<AnchorPoint> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(AnchorPoint::dimension),
            BlockPos.CODEC.fieldOf("pos").forGetter(AnchorPoint::pos),
            Codec.LONG.fieldOf("expires_at").forGetter(AnchorPoint::expiresAt)
    ).apply(instance, AnchorPoint::new));

    public boolean isAt(Level level, BlockPos blockPos) {
        return this.dimension == level.dimension() && this.pos.equals(blockPos);
    }
}
