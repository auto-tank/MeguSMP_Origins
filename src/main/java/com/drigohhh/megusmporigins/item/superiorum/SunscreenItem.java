package com.drigohhh.megusmporigins.item.superiorum;

import com.drigohhh.megusmporigins.registry.superiorum.SuperiorUmRegistry;
import com.drigohhh.megusmporigins.superiorum.OmenOfDestruction;
import com.drigohhh.megusmporigins.superiorum.SuperiorUm;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

import java.util.List;

// Protetor Solar: 8 bolas de argila em volta de um frasco de vidro (só a Superior Um consegue craftar, ver
// SunscreenCrafting). Bebido como uma poção: Resistência ao Fogo por 3 min e o efeito Protetor Solar por 3 min, que deixa a
// Superior Um andar no sol sem queimar e sem as penalidades do dia (elas somem na hora). Devolve o frasco.
public class SunscreenItem extends Item {
    public static final int DURATION_TICKS = 3 * 60 * 20;
    private static final int DRINK_TICKS = 32;

    public SunscreenItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return ItemUtils.startUsingInstantly(level, player, hand);
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.DRINK;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return DRINK_TICKS;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (!level.isClientSide) {
            entity.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, DURATION_TICKS, 0));
            entity.addEffect(new MobEffectInstance(SuperiorUmRegistry.SUNSCREEN_EFFECT, DURATION_TICKS, 0));
            if (entity instanceof ServerPlayer player && SuperiorUm.isSuperiorUm(player)) {
                OmenOfDestruction.clearDayPenalties(player);
            }
        }
        Player player = entity instanceof Player p ? p : null;
        if (player == null || !player.hasInfiniteMaterials()) {
            stack.shrink(1);
        }
        if (player == null || !player.hasInfiniteMaterials()) {
            if (stack.isEmpty()) {
                return new ItemStack(Items.GLASS_BOTTLE);
            }
            if (player != null && !player.getInventory().add(new ItemStack(Items.GLASS_BOTTLE))) {
                player.drop(new ItemStack(Items.GLASS_BOTTLE), false);
            }
        }
        return stack;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.megusmp_origins.sunscreen.desc").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("item.megusmp_origins.sunscreen.effects").withStyle(ChatFormatting.BLUE));
    }
}
