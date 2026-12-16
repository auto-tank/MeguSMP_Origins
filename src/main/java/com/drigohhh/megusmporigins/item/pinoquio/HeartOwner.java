package com.drigohhh.megusmporigins.item.pinoquio;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.UUID;

// De quem é o Coração de Corda e de qual "vida": cada vez que o coração sai do peito ele ganha uma vida nova, e as
// cópias de vidas passadas (devolvidas, viradas em coração ou duplicadas) viram pó (ver HeartTracker).
public record HeartOwner(UUID owner, String ownerName, UUID life) {
    public static final Codec<HeartOwner> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("owner").forGetter(HeartOwner::owner),
            Codec.STRING.fieldOf("owner_name").forGetter(HeartOwner::ownerName),
            UUIDUtil.CODEC.fieldOf("life").forGetter(HeartOwner::life)
    ).apply(instance, HeartOwner::new));

    public static final StreamCodec<ByteBuf, HeartOwner> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, HeartOwner::owner,
            ByteBufCodecs.STRING_UTF8, HeartOwner::ownerName,
            UUIDUtil.STREAM_CODEC, HeartOwner::life,
            HeartOwner::new
    );
}
