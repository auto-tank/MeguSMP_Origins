package com.drigohhh.megusmporigins.item.abysswalker;

import com.drigohhh.megusmporigins.abysswalker.TheHollow;
import com.drigohhh.megusmporigins.entity.abysswalker.RiftPortalEntity;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.joml.Vector3f;

// Void Key: só o Abysswalker consegue craftar (receita vanilla em data/megusmp_origins/recipe, trava em VoidKeyCrafting),
// mas qualquer um pode usar. Com o botão direito abre na hora uma fenda igual à do Riftwalk, 2 blocos à frente,
// aberta por 5s, que leva quem atravessar para o The Hollow (mesmo ponto de chegada); a chave é consumida.
// Brilha como encantada e, na mão, solta partículas roxas e de portal.
public class VoidKeyItem extends Item {
    private static final int RIFT_TICKS = 5 * 20;
    // Mesmo roxo das partículas da fenda e da âncora
    private static final ParticleOptions VOID_DUST = new DustParticleOptions(new Vector3f(0.55f, 0.2f, 0.95f), 0.8f);

    public VoidKeyItem(Properties properties) {
        super(properties);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        // Dentro do The Hollow a fenda não leva a lugar nenhum: a chave não é gasta
        if (TheHollow.isHollow(level)) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.literal("A chave não abre nada dentro do The Hollow"), true);
            }
            return InteractionResultHolder.fail(stack);
        }
        if (player instanceof ServerPlayer serverPlayer) {
            RiftPortalEntity.open(serverPlayer, RIFT_TICKS);
            stack.consume(1, player);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    // Na mão (principal ou secundária), partículas roxas e de portal em volta do corpo
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!level.isClientSide || !(entity instanceof Player player) || level.getGameTime() % 4 != 0) {
            return;
        }
        if (!selected && player.getOffhandItem() != stack) {
            return;
        }
        RandomSource random = level.getRandom();
        double x = player.getX() + (random.nextDouble() - 0.5) * 0.8;
        double y = player.getY() + 0.6 + random.nextDouble() * 0.6;
        double z = player.getZ() + (random.nextDouble() - 0.5) * 0.8;
        level.addParticle(VOID_DUST, x, y, z, 0, 0.02, 0);
        if (random.nextInt(3) == 0) {
            level.addParticle(ParticleTypes.PORTAL, x, y, z, (random.nextDouble() - 0.5) * 0.3, random.nextDouble() * 0.2,
                    (random.nextDouble() - 0.5) * 0.3);
        }
    }
}
