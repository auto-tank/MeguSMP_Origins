package com.drigohhh.megusmporigins.entity.anjo;

import com.drigohhh.megusmporigins.entity.phantomfantasia.PsychosisBodyEntity;
import com.drigohhh.megusmporigins.registry.anjo.AnjoRegistry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

// A estátua que o Construto (Anjo de Lore) deixa quando morre: ele mesmo, na pose em que caiu, todo em pedra (o
// IllusionCloneRenderer o desenha com a skin dele em tons de pedra, ver PlayerLookalike.isStone), sem armadura nem itens.
// Racha no meio do caminho e, depois de 2 segundos, vira pó e some. Intangível e nunca salva com o mundo.
public class ConstructStatueEntity extends PsychosisBodyEntity {
    private static final int LIFE = 40;
    private static final int CRACK_AT = 22;
    private static final BlockParticleOption STONE = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE.defaultBlockState());
    private static final BlockParticleOption DUST =
            new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.GRAVEL.defaultBlockState());

    public ConstructStatueEntity(EntityType<? extends ConstructStatueEntity> type, Level level) {
        super(type, level);
    }

    public static ConstructStatueEntity create(ServerPlayer owner) {
        ConstructStatueEntity statue = new ConstructStatueEntity(AnjoRegistry.CONSTRUCT_STATUE.get(), owner.level());
        statue.copyOwner(owner);
        // Só a pedra: nada do que ele vestia ou segurava
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            statue.setItemSlot(slot, ItemStack.EMPTY);
        }
        return statue;
    }

    // Petrifica no lugar, com o estalo da pedra se formando
    public void petrify() {
        if (!(level() instanceof ServerLevel level)) {
            return;
        }
        double y = getY() + getBbHeight() / 2;
        level.sendParticles(STONE, getX(), y, getZ(), 30, 0.3, 0.6, 0.3, 0.05);
        level.playSound(null, getX(), y, getZ(), SoundEvents.STONE_PLACE, SoundSource.PLAYERS, 1.2f, 0.6f);
        level.playSound(null, getX(), y, getZ(), SoundEvents.BASALT_PLACE, SoundSource.PLAYERS, 1.0f, 0.7f);
        level.playSound(null, getX(), y, getZ(), SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS, 0.5f, 0.5f);
    }

    // Fica até virar pó (o PsychosisBodyEntity a tiraria do mundo sem o dono)
    @Override
    protected boolean isActive() {
        return true;
    }

    @Override
    public boolean isStone() {
        return true;
    }

    // Com a skin dele, mas o modelo de jogador comum (o modelo do CustomPlayerModels não ficaria de pedra)
    @Override
    public boolean wearsOwnerModel() {
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level) || isRemoved()) {
            return;
        }
        double y = getY() + getBbHeight() / 2;
        if (tickCount == CRACK_AT) {
            // Racha
            level.sendParticles(STONE, getX(), y, getZ(), 12, 0.25, 0.6, 0.25, 0.02);
            level.playSound(null, getX(), y, getZ(), SoundEvents.DEEPSLATE_HIT, SoundSource.PLAYERS, 1.0f, 0.6f);
            level.playSound(null, getX(), y, getZ(), SoundEvents.POINTED_DRIPSTONE_LAND, SoundSource.PLAYERS, 0.7f, 0.5f);
        } else if (tickCount > CRACK_AT && tickCount % 3 == 0) {
            level.sendParticles(DUST, getX(), y, getZ(), 2, 0.25, 0.7, 0.25, 0.0);
        }
        if (tickCount >= LIFE) {
            // Vira pó e some
            level.sendParticles(STONE, getX(), y, getZ(), 80, 0.3, 0.7, 0.3, 0.12);
            level.sendParticles(DUST, getX(), y, getZ(), 40, 0.4, 0.8, 0.4, 0.0);
            level.sendParticles(ParticleTypes.POOF, getX(), y, getZ(), 15, 0.3, 0.6, 0.3, 0.02);
            level.playSound(null, getX(), y, getZ(), SoundEvents.STONE_BREAK, SoundSource.PLAYERS, 1.2f, 0.7f);
            level.playSound(null, getX(), y, getZ(), SoundEvents.GRAVEL_BREAK, SoundSource.PLAYERS, 1.0f, 0.6f);
            level.playSound(null, getX(), y, getZ(), SoundEvents.SAND_BREAK, SoundSource.PLAYERS, 0.8f, 0.5f);
            discard();
        }
    }

    // Intangível: nada a acerta, empurra ou machuca (some sozinha em 2s)
    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }
}
