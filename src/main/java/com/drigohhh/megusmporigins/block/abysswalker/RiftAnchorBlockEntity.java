package com.drigohhh.megusmporigins.block.abysswalker;

import com.drigohhh.megusmporigins.registry.abysswalker.AbysswalkerRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.UUID;

// Guarda de quem é a âncora e quando ela se desfaz (salvo com o chunk). Se o chunk estava descarregado na hora de
// vencer, ela some assim que ele carregar de novo; o aviso ao dono fica com RiftAnchor (no tick dele).
public class RiftAnchorBlockEntity extends BlockEntity {
    @Nullable
    private UUID owner;
    private long expiresAt;

    public RiftAnchorBlockEntity(BlockPos pos, BlockState state) {
        super(AbysswalkerRegistry.RIFT_ANCHOR_ENTITY.get(), pos, state);
    }

    public void setup(UUID owner, long expiresAt) {
        this.owner = owner;
        this.expiresAt = expiresAt;
        setChanged();
    }

    @Nullable
    public UUID owner() {
        return this.owner;
    }

    public long expiresAt() {
        return this.expiresAt;
    }

    public static void serverTick(ServerLevel level, BlockPos pos, BlockState state, RiftAnchorBlockEntity anchor) {
        // Sem dono (colocada por comando, por exemplo) ou vencida: some
        if (level.getGameTime() % 20 == 0 && (anchor.owner == null || level.getGameTime() >= anchor.expiresAt)) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (this.owner != null) {
            tag.putUUID("owner", this.owner);
        }
        tag.putLong("expires_at", this.expiresAt);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        this.owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        this.expiresAt = tag.getLong("expires_at");
    }
}
