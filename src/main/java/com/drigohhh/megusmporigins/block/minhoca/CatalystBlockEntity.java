package com.drigohhh.megusmporigins.block.minhoca;

import com.drigohhh.megusmporigins.minhoca.Catalysts;
import com.drigohhh.megusmporigins.registry.minhoca.MinhocaRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.UUID;

// Guarda de quem é o catalisador (salvo com o chunk). O resto fica em Catalysts.
public class CatalystBlockEntity extends BlockEntity {
    @Nullable
    private UUID owner;
    // Quem está quebrando agora (não é salvo)
    @Nullable
    private UUID breaker;

    public CatalystBlockEntity(BlockPos pos, BlockState state) {
        super(MinhocaRegistry.CATALYST_ENTITY.get(), pos, state);
    }

    public void setOwner(UUID owner) {
        this.owner = owner;
        setChanged();
    }

    @Nullable
    public UUID owner() {
        return this.owner;
    }

    void setBreaker(UUID breaker) {
        this.breaker = breaker;
    }

    @Nullable
    UUID breaker() {
        return this.breaker;
    }

    // Estabilizou com o chunk descarregado: acende ao carregar
    static void serverTick(Level level, BlockPos pos, BlockState state, CatalystBlockEntity catalyst) {
        if (level.getGameTime() % 20 == 0 && level instanceof ServerLevel server && Catalysts.isReady(server, pos)) {
            Catalysts.light(server, pos);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (this.owner != null) {
            tag.putUUID("owner", this.owner);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        this.owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
    }
}
