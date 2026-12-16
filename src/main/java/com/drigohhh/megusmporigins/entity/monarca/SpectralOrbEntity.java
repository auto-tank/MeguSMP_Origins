package com.drigohhh.megusmporigins.entity.monarca;

import com.drigohhh.megusmporigins.entity.DroppedItemEntity;
import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;

import javax.annotation.Nullable;
import java.util.UUID;

// O Orbe Espectral caído no chão. Não é a entidade de item vanilla (ver DroppedItemEntity e SpectralOrbItem.createEntity):
// nenhum mob o pega, do vanilla ou de mods. Para os jogadores valem as regras do item vanilla: o orbe que caiu de uma
// captura, só quem capturou pega (Possession). De resto ele se comporta como um item: some depois de 5 minutos, atravessa
// portais e se perde em explosões, cactos e no vazio (fogo e lava não o destroem, como o item).
public class SpectralOrbEntity extends DroppedItemEntity {
    // Os valores do ItemEntity vanilla
    private static final int DEFAULT_LIFESPAN = 6000;
    private static final int INFINITE_LIFETIME = -32768;

    // Quem pode pegar (null = qualquer jogador)
    @Nullable
    private UUID owner;
    private int age;
    private int lifespan = DEFAULT_LIFESPAN;
    private int health = 5;
    // O item vanilla cujo lugar ele tomou, até o primeiro tick (ver tick)
    @Nullable
    private ItemEntity replaced;

    public SpectralOrbEntity(EntityType<? extends SpectralOrbEntity> type, Level level) {
        super(type, level);
    }

    // Toma o lugar da entidade de item vanilla, no mesmo ponto, com o mesmo impulso e as mesmas regras de quem pega
    public static SpectralOrbEntity replacing(ServerLevel level, Entity location, ItemStack stack) {
        SpectralOrbEntity orb = new SpectralOrbEntity(MonarcaRegistry.DROPPED_ORB.get(), level);
        orb.setPos(location.getX(), location.getY(), location.getZ());
        orb.setItem(stack.copy());
        orb.setDeltaMovement(location.getDeltaMovement());
        if (location instanceof ItemEntity item) {
            orb.adopt(item);
            orb.replaced = item;
        }
        return orb;
    }

    private void adopt(ItemEntity item) {
        // O tempo até poder ser pego só sai do item vanilla pelos dados salvos dele
        CompoundTag tag = new CompoundTag();
        item.addAdditionalSaveData(tag);
        setPickupDelay(tag.getShort("PickupDelay"));
        owner = item.getTarget();
        age = item.getAge();
        lifespan = item.lifespan;
    }

    // Esta entidade entra no mundo um instante depois de o item vanilla sair, e quem o largou ainda mexe nele nesse
    // meio-tempo: o /give larga um item só de enfeite (que não pode ser pego e some no tick seguinte)
    @Override
    public void tick() {
        if (replaced != null) {
            adopt(replaced);
            replaced = null;
        }
        super.tick();
    }

    @Override
    protected void serverTick() {
        if (age != INFINITE_LIFETIME && ++age >= lifespan) {
            discard();
        }
    }

    // Quem pega é um item vanilla que nunca entra no mundo: valem a regra do dono, os bloqueios das outras origens
    // (ItemEntityPickupEvent), as estatísticas e as mochilas de outros mods, como num item comum
    @Override
    public void playerTouch(Player player) {
        if (level().isClientSide || hasPickupDelay() || isRemoved()) {
            return;
        }
        ItemEntity item = new ItemEntity(level(), getX(), getY(), getZ(), getItem().copy());
        item.setNoPickUpDelay();
        item.setTarget(owner);
        item.playerTouch(player);
        if (item.isRemoved() || item.getItem().isEmpty()) {
            sendTakeAnimation(player);
            discard();
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (isInvulnerableTo(source) || !getItem().canBeHurtBy(source)) {
            return false;
        }
        if (!level().isClientSide) {
            markHurt();
            health = (int) (health - amount);
            gameEvent(GameEvent.ENTITY_DAMAGE, source.getEntity());
            if (health <= 0) {
                discard();
            }
        }
        return true;
    }

    @Override
    protected MovementEmission getMovementEmission() {
        return MovementEmission.NONE;
    }

    @Override
    public SoundSource getSoundSource() {
        return SoundSource.AMBIENT;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putShort("Health", (short) health);
        tag.putShort("Age", (short) age);
        tag.putInt("Lifespan", lifespan);
        if (owner != null) {
            tag.putUUID("Owner", owner);
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        health = tag.getShort("Health");
        age = tag.getShort("Age");
        lifespan = tag.contains("Lifespan") ? tag.getInt("Lifespan") : DEFAULT_LIFESPAN;
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
    }
}
