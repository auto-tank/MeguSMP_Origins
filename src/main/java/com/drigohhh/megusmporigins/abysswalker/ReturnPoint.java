package com.drigohhh.megusmporigins.abysswalker;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

// A última posição do jogador no Overworld, no Nether ou no End (dimensão, posição exata e para onde olhava) e as outras
// dimensões por onde ele passou desde então, na ordem e sem repetir. A lista é só o registro do caminho: a volta usa
// sempre a posição. Ela some quando ele chega a uma das três (ver TheHollow.onChangedDimension).
public record ReturnPoint(ResourceKey<Level> dimension, Vec3 position, float yRot, float xRot, List<ResourceKey<Level>> visited) {
    public static final Codec<ReturnPoint> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(ReturnPoint::dimension),
            Vec3.CODEC.fieldOf("position").forGetter(ReturnPoint::position),
            Codec.FLOAT.fieldOf("y_rot").forGetter(ReturnPoint::yRot),
            Codec.FLOAT.fieldOf("x_rot").forGetter(ReturnPoint::xRot),
            ResourceKey.codec(Registries.DIMENSION).listOf().optionalFieldOf("visited", List.of()).forGetter(ReturnPoint::visited)
    ).apply(instance, ReturnPoint::new));

    // Onde o jogador está agora, com a lista vazia
    public static ReturnPoint at(ServerPlayer player) {
        return new ReturnPoint(player.level().dimension(), player.position(), player.getYRot(), player.getXRot(), List.of());
    }

    // O mesmo ponto, com mais uma dimensão na lista
    public ReturnPoint visiting(ResourceKey<Level> other) {
        if (this.visited.contains(other)) {
            return this;
        }
        List<ResourceKey<Level>> longer = new ArrayList<>(this.visited);
        longer.add(other);
        return new ReturnPoint(this.dimension, this.position, this.yRot, this.xRot, List.copyOf(longer));
    }
}
