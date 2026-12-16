package com.drigohhh.megusmporigins.entity.pinoquio;

import com.drigohhh.megusmporigins.entity.DroppedItemEntity;
import com.drigohhh.megusmporigins.pinoquio.HeartTracker;
import com.drigohhh.megusmporigins.registry.pinoquio.PinoquioRegistry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;

// O Órgão P caído no chão. Não é a entidade de item vanilla (ver DroppedItemEntity e ClockworkHeartItem.createEntity): só
// jogadores o pegam, e nada o destrói (fogo, lava, explosão, cacto, tempo). O pulsar e as vozes, a vida do coração e o que
// acontece no /kill e no vazio ficam em HeartTracker. No cliente, DroppedHeartRenderer o desenha como um item caído que
// treme.
public class DroppedHeartEntity extends DroppedItemEntity {
    // Ejetado do peito ou largado por alguém, ele voa um pouco antes de poder ser pego (o mesmo tempo do vanilla)
    public static final int PICKUP_DELAY = 40;

    public DroppedHeartEntity(EntityType<? extends DroppedHeartEntity> type, Level level) {
        super(type, level);
    }

    public DroppedHeartEntity(Level level, double x, double y, double z, ItemStack stack) {
        this(PinoquioRegistry.DROPPED_HEART.get(), level);
        setPos(x, y, z);
        setItem(stack);
    }

    // Toma o lugar da entidade de item vanilla, no mesmo ponto e com o mesmo impulso
    public static DroppedHeartEntity replacing(ServerLevel level, Entity location, ItemStack stack) {
        DroppedHeartEntity heart = new DroppedHeartEntity(level, location.getX(), location.getY(), location.getZ(), stack.copy());
        heart.setDeltaMovement(location.getDeltaMovement());
        if (location instanceof ItemEntity item && item.hasPickUpDelay()) {
            heart.setPickupDelay(PICKUP_DELAY);
        }
        HeartTracker.onGround(heart);
        return heart;
    }

    @Override
    protected void serverTick() {
        HeartTracker.onGroundTick(this);
    }

    // Só jogadores o pegam, encostando nele como num item comum (com a mesma animação de "voar até a mão")
    @Override
    public void playerTouch(Player player) {
        if (level().isClientSide || hasPickupDelay() || isRemoved() || !(player instanceof ServerPlayer serverPlayer)
                || !HeartTracker.canPickUp(serverPlayer)) {
            return;
        }
        ItemStack stack = getItem();
        if (serverPlayer.getInventory().add(stack.copy())) {
            sendTakeAnimation(serverPlayer);
            HeartTracker.onPickedUp(serverPlayer, stack);
            discard();
        }
    }

    // Nada o destrói: nem fogo, lava, explosão, cacto ou golpes
    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    // Explosões também não o arremessam (longe demais ele poderia acabar no vazio)
    @Override
    public boolean ignoreExplosion(Explosion explosion) {
        return true;
    }

    // /kill: tentaram apagar o Órgão P (o dono virar o coração já tira esta entidade do mundo)
    @Override
    public void kill() {
        if (!level().isClientSide && !isRemoved()) {
            HeartTracker.onHeartKilled(this);
        }
        if (!isRemoved()) {
            discard();
        }
    }

    // Caiu no vazio: o dono morre de vez
    @Override
    protected void onBelowWorld() {
        if (!level().isClientSide && !isRemoved()) {
            HeartTracker.onHeartLostInVoid(this);
        }
        if (!isRemoved()) {
            discard();
        }
    }

    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return false;
    }
}
