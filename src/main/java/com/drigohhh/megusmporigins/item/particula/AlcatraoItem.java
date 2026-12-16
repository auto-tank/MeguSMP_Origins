package com.drigohhh.megusmporigins.item.particula;

import com.drigohhh.megusmporigins.particula.AlcatraoData;
import com.drigohhh.megusmporigins.registry.particula.ParticulaRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

// O Alcatrão do Senhor da Praia dos Mortos (TarDrain): bebe-se como um frasco (com os efeitos e a demora da maçã
// dourada), mas só quem o criou consegue beber; os outros podem carregar e guardar. Ele seca em poucos segundos (o tempo
// vem da durabilidade gasta): seco, some de onde estiver, inclusive da boca de quem demorou a comer.
public class AlcatraoItem extends Item {
    public AlcatraoItem(Properties properties) {
        super(properties);
    }

    public static ItemStack create(ServerPlayer owner, long expiresAt, int lifetime) {
        ItemStack stack = new ItemStack(ParticulaRegistry.ALCATRAO.get());
        stack.set(ParticulaRegistry.ALCATRAO_DATA.get(),
                new AlcatraoData(owner.getUUID(), owner.getGameProfile().getName(), expiresAt, lifetime));
        return stack;
    }

    @Nullable
    public static AlcatraoData data(ItemStack stack) {
        return stack.get(ParticulaRegistry.ALCATRAO_DATA.get());
    }

    // Sem dados (de um comando, por exemplo) conta como seco
    public static boolean isDried(ItemStack stack, Level level) {
        AlcatraoData data = data(stack);
        return data == null || data.driedAt(level.getGameTime());
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        AlcatraoData data = data(stack);
        if (data == null || isDried(stack, level)) {
            return InteractionResultHolder.fail(stack);
        }
        if (!data.owner().equals(player.getUUID())) {
            player.displayClientMessage(Component.literal("Só " + data.ownerName() + " pode consumir este Alcatrão"), true);
            return InteractionResultHolder.fail(stack);
        }
        return super.use(level, player, hand);
    }

    // É um frasco: bebe-se (a mesma demora de 1,6s), com o som grosso do mel, como a garrafa de mel do vanilla
    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.DRINK;
    }

    @Override
    public SoundEvent getDrinkingSound() {
        return SoundEvents.HONEY_DRINK;
    }

    @Override
    public SoundEvent getEatingSound() {
        return SoundEvents.HONEY_DRINK;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (isDried(stack, level)) {
            stack.shrink(1);
            return stack;
        }
        return super.finishUsingItem(stack, level, entity);
    }

    // Secou no inventário (ou na mão, no meio da mordida): some
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slotId, boolean isSelected) {
        if (level.isClientSide || !isDried(stack, level)) {
            return;
        }
        stack.setCount(0);
        ((ServerLevel) level).sendParticles(ParticleTypes.SQUID_INK, entity.getX(), entity.getY() + 1.0, entity.getZ(),
                4, 0.2, 0.2, 0.2, 0.0);
        if (entity instanceof ServerPlayer player) {
            player.displayClientMessage(Component.literal("O Alcatrão secou").withStyle(ChatFormatting.DARK_GRAY), true);
        }
    }

    // Secou no chão: some
    @Override
    public boolean onEntityItemUpdate(ItemStack stack, ItemEntity entity) {
        if (!entity.level().isClientSide && isDried(stack, entity.level())) {
            entity.discard();
            return true;
        }
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        AlcatraoData data = data(stack);
        if (data != null) {
            tooltip.add(Component.literal("Só " + data.ownerName() + " pode consumir").withStyle(ChatFormatting.GRAY));
        }
    }
}
