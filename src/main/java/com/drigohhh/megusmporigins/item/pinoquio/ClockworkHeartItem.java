package com.drigohhh.megusmporigins.item.pinoquio;

import com.drigohhh.megusmporigins.entity.pinoquio.DroppedHeartEntity;
import com.drigohhh.megusmporigins.pinoquio.HeartTracker;
import com.drigohhh.megusmporigins.registry.pinoquio.PinoquioRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

// Órgão P: o coração de corda do Pinóquio, ejetado do peito quando o corpo dele para (ver ClockworkBody).
// - Não cabe em shulker box, bundle nem em mochilas que sigam a mesma regra vanilla de "shulker dentro de shulker".
// - Combustível infinito que não se gasta: ao queimá-lo, a fornalha (ou o Blaze Burner do Create) recebe ele mesmo de
//   volta, como o balde de lava devolve o balde. O tempo de queima está em data/neoforge/data_maps/item/furnace_fuels.
// - No chão ele vira a entidade própria dele (DroppedHeartEntity): nada o destrói e só jogadores o pegam.
public class ClockworkHeartItem extends Item {

    public ClockworkHeartItem(Properties properties) {
        super(properties);
    }

    // O Órgão P de uma vida do dono
    public static ItemStack create(ServerPlayer owner, UUID life) {
        ItemStack stack = new ItemStack(PinoquioRegistry.CLOCKWORK_HEART.get());
        stack.set(PinoquioRegistry.HEART_OWNER.get(), new HeartOwner(owner.getUUID(), owner.getGameProfile().getName(), life));
        return stack;
    }

    // Dono e vida do Órgão P, ou null se o item não é um Órgão P de alguém
    @Nullable
    public static HeartOwner ownerOf(ItemStack stack) {
        return stack.is(PinoquioRegistry.CLOCKWORK_HEART.get()) ? stack.get(PinoquioRegistry.HEART_OWNER.get()) : null;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        HeartOwner owner = stack.get(PinoquioRegistry.HEART_OWNER.get());
        if (owner != null) {
            tooltip.add(Component.translatable("item.megusmp_origins.clockwork_heart.owner", owner.ownerName())
                    .withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(Component.translatable("item.megusmp_origins.clockwork_heart.desc")
                .withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC));
    }

    @Override
    public boolean canFitInsideContainerItems() {
        return false;
    }

    @Override
    public boolean hasCraftingRemainingItem(ItemStack stack) {
        return true;
    }

    // O mesmo item (mesmo dono e mesma vida) volta para onde estava
    @Override
    public ItemStack getCraftingRemainingItem(ItemStack stack) {
        return stack.copyWithCount(1);
    }

    @Override
    public boolean hasCustomEntity(ItemStack stack) {
        return true;
    }

    // O NeoForge troca a entidade de item vanilla por esta quando o Órgão P cai no mundo (largado, derrubado, ao quebrar
    // o baú em que estava...)
    @Nullable
    @Override
    public Entity createEntity(Level level, Entity location, ItemStack stack) {
        return level instanceof ServerLevel serverLevel ? DroppedHeartEntity.replacing(serverLevel, location, stack) : null;
    }

    // No inventário de um jogador: avisa quem carrega e onde, pulsa e fala baixinho
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slotId, boolean isSelected) {
        if (entity instanceof ServerPlayer player) {
            HeartTracker.onCarriedTick(player, stack);
        }
    }

    // Se algum dia ele existir como item vanilla no chão (antes da troca de entidade), nada o machuca
    @Override
    public boolean canBeHurtBy(ItemStack stack, DamageSource source) {
        return false;
    }
}
