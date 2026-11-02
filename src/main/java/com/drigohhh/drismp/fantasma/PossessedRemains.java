package com.drigohhh.drismp.fantasma;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.world.item.ItemStack;

import java.util.List;

// O que o mob possuído deixaria cair ao morrer (itens e XP). Fica guardado com o Fantasma enquanto ele usa o corpo e
// só cai quando o corpo explode (ou quando ele morre), que é quando o mob morre de verdade.
public record PossessedRemains(List<ItemStack> items, int experience) {
    public static final Codec<PossessedRemains> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ItemStack.CODEC.listOf().fieldOf("items").forGetter(PossessedRemains::items),
            Codec.INT.fieldOf("experience").forGetter(PossessedRemains::experience)
    ).apply(instance, PossessedRemains::new));
}
