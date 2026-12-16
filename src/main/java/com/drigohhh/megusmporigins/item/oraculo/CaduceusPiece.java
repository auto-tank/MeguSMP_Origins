package com.drigohhh.megusmporigins.item.oraculo;

import com.drigohhh.megusmporigins.oraculo.CaduceusWeapon;
import com.drigohhh.megusmporigins.oraculo.Shin;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

// O Caduceus e as armas em que ele se molda (ver Caduceus): o que todos têm em comum. Só existem no inventário de um
// Oráculo do Indicador: com outro jogador somem, largados no chão somem (e o Caduceus volta ao dono, como Caduceus), não
// quebram e não podem ser largados com a tecla de soltar.
public interface CaduceusPiece {
    // A arma em que ele está moldado, ou null no Caduceus neutro
    @Nullable
    CaduceusWeapon weapon();

    static boolean is(ItemStack stack) {
        return stack.getItem() instanceof CaduceusPiece;
    }

    static boolean isNeutral(ItemStack stack) {
        return is(stack) && weaponOf(stack) == null;
    }

    @Nullable
    static CaduceusWeapon weaponOf(ItemStack stack) {
        return stack.getItem() instanceof CaduceusPiece piece ? piece.weapon() : null;
    }

    // Inquebrável (sem a linha "Inquebrável" na descrição) e um só por espaço
    static Item.Properties properties(Item.Properties properties) {
        return properties.stacksTo(1).fireResistant().component(DataComponents.UNBREAKABLE, new Unbreakable(false));
    }

    // O nome em dourado
    static Component name(Component name) {
        return name.copy().withStyle(ChatFormatting.GOLD);
    }

    static void tooltip(String descriptionId, List<Component> tooltip) {
        tooltip.add(Component.translatable(descriptionId + ".desc").withStyle(ChatFormatting.GRAY));
    }

    // Com quem não é Oráculo do Indicador, some
    static void inventoryTick(ItemStack stack, Level level, Entity entity) {
        if (!level.isClientSide && entity instanceof Player player && !Shin.isOraculo(player)) {
            stack.setCount(0);
        }
    }

    // Caído no chão ele nunca fica
    static boolean onEntityItemUpdate(ItemEntity entity) {
        if (!entity.level().isClientSide) {
            entity.discard();
        }
        return true;
    }
}
