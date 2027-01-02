package com.drigohhh.megusmporigins.item.minhoca;

import com.drigohhh.megusmporigins.block.minhoca.CatalystBlock;
import com.drigohhh.megusmporigins.block.minhoca.CatalystBlockEntity;
import com.drigohhh.megusmporigins.minhoca.CatalystTier;
import com.drigohhh.megusmporigins.minhoca.Catalysts;
import com.drigohhh.megusmporigins.minhoca.CosmicWorm;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;

import java.util.List;
import java.util.UUID;

// O catalisador espacial na mão. Quem decide se ele pode ser colocado é o servidor (Catalysts.mayPlace): o cliente não
// adianta o bloco, senão ele apareceria e sumiria quando a resposta é não (ou uma explosão).
// No chão: nada o destrói, só a dona o pega (quem o largou, se é uma Minhoca Cósmica) e, caindo no void, ele volta para o
// inventário dela.
public class CatalystItem extends BlockItem {
    // Abaixo do fundo do mundo por isso, é o void
    private static final int VOID_DEPTH = 8;

    public CatalystItem(CatalystBlock block, Properties properties) {
        super(block, properties);
    }

    private CatalystTier tier() {
        return ((CatalystBlock) getBlock()).tier();
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        if (context.getLevel().isClientSide) {
            return context.canPlace() ? InteractionResult.SUCCESS : InteractionResult.FAIL;
        }
        if (!(context.getPlayer() instanceof ServerPlayer player) || !context.canPlace()
                || !Catalysts.mayPlace(player, tier())) {
            return InteractionResult.FAIL;
        }
        BlockPos pos = context.getClickedPos();
        InteractionResult result = super.place(context);
        if (result.consumesAction() && context.getLevel().getBlockEntity(pos) instanceof CatalystBlockEntity catalyst) {
            catalyst.setOwner(player.getUUID());
            Catalysts.onPlaced(player, pos, tier());
        }
        return result;
    }

    @Override
    public boolean canBeHurtBy(ItemStack stack, DamageSource source) {
        return source.is(DamageTypes.FELL_OUT_OF_WORLD) || source.is(DamageTypes.GENERIC_KILL);
    }

    @Override
    public boolean onEntityItemUpdate(ItemStack stack, ItemEntity entity) {
        if (!(entity.level() instanceof ServerLevel level)) {
            return false;
        }
        // Largado por uma Minhoca Cósmica: fica dela
        if (entity.getTarget() == null && entity.tickCount < 5 && entity.getOwner() instanceof ServerPlayer thrower
                && CosmicWorm.isWorm(thrower)) {
            entity.setTarget(thrower.getUUID());
            entity.setUnlimitedLifetime();
        }
        if (entity.getY() > level.getMinBuildHeight() - VOID_DEPTH) {
            return false;
        }
        UUID owner = entity.getTarget();
        ServerPlayer player = owner == null ? null : level.getServer().getPlayerList().getPlayer(owner);
        if (player == null || !player.isAlive()) {
            // Ela não está no jogo: ele espera na beira do void, sem cair
            entity.setDeltaMovement(0, 0, 0);
            entity.setNoGravity(true);
            entity.setPos(entity.getX(), level.getMinBuildHeight() - VOID_DEPTH + 1, entity.getZ());
            return false;
        }
        player.getInventory().placeItemBackInInventory(stack.copy());
        player.displayClientMessage(Component.translatable("message.megusmp_origins.worm.catalyst_void"), true);
        entity.discard();
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.megusmp_origins.catalisador.tooltip." + tier().name().toLowerCase(java.util.Locale.ROOT))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.megusmp_origins.catalisador.tooltip").withStyle(ChatFormatting.DARK_PURPLE));
    }
}
