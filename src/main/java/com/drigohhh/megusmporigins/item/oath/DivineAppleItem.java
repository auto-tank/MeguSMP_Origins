package com.drigohhh.megusmporigins.item.oath;

import com.drigohhh.megusmporigins.oath.Oath;
import com.drigohhh.megusmporigins.oath.Oaths;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

// A Maçã Divina de um Deus: comida como a maçã encantada, mas o que ela faz depende do juramento de quem come (Oaths)
public class DivineAppleItem extends Item {
    private final Oath god;

    public DivineAppleItem(Oath god, Item.Properties properties) {
        super(properties);
        this.god = god;
    }

    public Oath god() {
        return god;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        ItemStack result = super.finishUsingItem(stack, level, entity);
        if (!level.isClientSide && entity instanceof ServerPlayer player) {
            Oaths.eat(player, god);
        }
        return result;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.megusmp_origins.divine_apple_" + god.key + ".desc")
                .withStyle(style -> style.withColor(god.color)));
    }
}
