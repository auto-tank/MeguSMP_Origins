package com.drigohhh.megusmporigins.particula;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

// O piche numa arma (componente megusmp_origins:tar_coat, ver TarWeapons): o nível (1 = afiada; 2 = também murcha os golpes) e o
// gameTime em que ele seca
public record TarCoat(int level, long expiresAt) {
    public static final Codec<TarCoat> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.fieldOf("level").forGetter(TarCoat::level),
            Codec.LONG.fieldOf("expires_at").forGetter(TarCoat::expiresAt)
    ).apply(instance, TarCoat::new));

    public static final StreamCodec<ByteBuf, TarCoat> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, TarCoat::level,
            ByteBufCodecs.VAR_LONG, TarCoat::expiresAt,
            TarCoat::new
    );

    public boolean activeAt(long gameTime) {
        return gameTime < expiresAt;
    }
}
