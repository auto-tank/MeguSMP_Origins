package com.drigohhh.megusmporigins.particula;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.UUID;

// O Alcatrão (componente megusmp_origins:alcatrao, ver AlcatraoItem): de quem é (só ele come), o gameTime em que seca e quanto
// tempo ele durava ao ser criado (para a barrinha de tempo no ícone)
public record AlcatraoData(UUID owner, String ownerName, long expiresAt, int lifetime) {
    public static final Codec<AlcatraoData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("owner").forGetter(AlcatraoData::owner),
            Codec.STRING.fieldOf("owner_name").forGetter(AlcatraoData::ownerName),
            Codec.LONG.fieldOf("expires_at").forGetter(AlcatraoData::expiresAt),
            Codec.INT.fieldOf("lifetime").forGetter(AlcatraoData::lifetime)
    ).apply(instance, AlcatraoData::new));

    public static final StreamCodec<ByteBuf, AlcatraoData> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, AlcatraoData::owner,
            ByteBufCodecs.STRING_UTF8, AlcatraoData::ownerName,
            ByteBufCodecs.VAR_LONG, AlcatraoData::expiresAt,
            ByteBufCodecs.VAR_INT, AlcatraoData::lifetime,
            AlcatraoData::new
    );

    public boolean driedAt(long gameTime) {
        return gameTime >= expiresAt;
    }
}
