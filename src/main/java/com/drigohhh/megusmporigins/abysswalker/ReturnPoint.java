package com.drigohhh.megusmporigins.abysswalker;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

// De onde o jogador veio ao entrar no The Hollow: dimensão, posição exata e para onde olhava
public record ReturnPoint(ResourceKey<Level> dimension, Vec3 position, float yRot, float xRot) {
    public static final Codec<ReturnPoint> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(ReturnPoint::dimension),
            Vec3.CODEC.fieldOf("position").forGetter(ReturnPoint::position),
            Codec.FLOAT.fieldOf("y_rot").forGetter(ReturnPoint::yRot),
            Codec.FLOAT.fieldOf("x_rot").forGetter(ReturnPoint::xRot)
    ).apply(instance, ReturnPoint::new));
}
