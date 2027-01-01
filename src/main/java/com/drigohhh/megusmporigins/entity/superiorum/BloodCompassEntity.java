package com.drigohhh.megusmporigins.entity.superiorum;

import com.drigohhh.megusmporigins.registry.superiorum.SuperiorUmRegistry;
import com.drigohhh.megusmporigins.superiorum.SuperiorUm;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.UUID;

// A bússola de sangue do Kekkijutsu Tenkai: Hakkai Satsu (ver HakkaiSatsu), no chão onde ela usou: um desenho de 8x8
// blocos, como uma bússola de floco de neve com seis olhos nas pontas (BloodCompassRenderer), que fica 30s e some.
// - Os inimigos da dona dentro dela (verificados a cada CHECK_INTERVAL) recebem Lentidão II de 5s, renovada enquanto
//   estiverem dentro: ao sair, ela ainda dura 5s.
// - O som: a flauta no primeiro instante e o sangue borbulhando enquanto ela existir.
// O momento em que ela nasceu vai sincronizado (quem chega perto depois vê a bússola na idade certa).
public class BloodCompassEntity extends Entity {
    public static final int LIFETIME = 30 * 20;
    public static final float RADIUS = 4.0f;
    private static final int CHECK_INTERVAL = 5;
    private static final int SLOW_TICKS = 5 * 20;
    private static final int FADE_TICKS = 40;
    // A frase da flauta: {tick, nota do bloco musical (0 a 24)}. Uma escala japonesa (in), descendo no fim
    private static final int[][] FLUTE = {{0, 9}, {5, 12}, {10, 13}, {16, 16}, {24, 17}, {30, 16}, {36, 13}, {46, 12},
            {52, 9}, {64, 8}};

    private static final EntityDataAccessor<Long> DATA_BORN =
            SynchedEntityData.defineId(BloodCompassEntity.class, EntityDataSerializers.LONG);

    @Nullable
    private UUID owner;
    private int nextBubble = 2;

    public BloodCompassEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static void spawn(ServerLevel level, Vec3 feet, ServerPlayer owner) {
        BloodCompassEntity compass = new BloodCompassEntity(SuperiorUmRegistry.BLOOD_COMPASS.get(), level);
        compass.setPos(feet.x, feet.y, feet.z);
        compass.owner = owner.getUUID();
        compass.entityData.set(DATA_BORN, level.getGameTime());
        level.addFreshEntity(compass);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_BORN, 0L);
    }

    // A idade em ticks (no cliente, pelo relógio do mundo, que anda junto com o do servidor)
    public float age(float partialTick) {
        long born = this.entityData.get(DATA_BORN);
        if (born == 0L) {
            return this.tickCount + partialTick;
        }
        return Math.max(0.0f, this.level().getGameTime() - born + partialTick);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        int age = this.tickCount;
        if (age >= LIFETIME) {
            discard();
            return;
        }
        sounds(level, age);
        if (age % CHECK_INTERVAL == 0) {
            slowFoes(level);
        }
        particles(level, age);
    }

    private void sounds(ServerLevel level, int age) {
        for (int[] note : FLUTE) {
            if (note[0] == age) {
                float pitch = (float) Math.pow(2.0, (note[1] - 12) / 12.0);
                level.playSound(null, getX(), getY() + 1.0, getZ(), SoundEvents.NOTE_BLOCK_FLUTE.value(),
                        SoundSource.PLAYERS, 1.6f, pitch);
                // Uma oitava abaixo, mais baixa: a flauta ecoando
                level.playSound(null, getX(), getY() + 1.0, getZ(), SoundEvents.NOTE_BLOCK_FLUTE.value(),
                        SoundSource.PLAYERS, 0.6f, pitch * 0.5f);
            }
        }
        // O sangue borbulhando: intenso nos primeiros segundos, depois mais espaçado
        if (age >= nextBubble) {
            boolean intense = age < 60;
            double x = getX() + (this.random.nextDouble() * 2.0 - 1.0) * RADIUS * 0.8;
            double z = getZ() + (this.random.nextDouble() * 2.0 - 1.0) * RADIUS * 0.8;
            level.playSound(null, x, getY(), z, SoundEvents.LAVA_POP, SoundSource.PLAYERS,
                    intense ? 0.9f : 0.5f, 0.5f + this.random.nextFloat() * 0.3f);
            level.playSound(null, x, getY(), z, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.PLAYERS,
                    intense ? 1.0f : 0.6f, 0.4f + this.random.nextFloat() * 0.3f);
            nextBubble = age + (intense ? 3 + this.random.nextInt(5) : 12 + this.random.nextInt(14));
        }
        if (age == LIFETIME - FADE_TICKS) {
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.0f, 0.5f);
        }
    }

    private void slowFoes(ServerLevel level) {
        ServerPlayer player = owner == null ? null : level.getServer().getPlayerList().getPlayer(owner);
        if (player == null || player.level() != level) {
            return;
        }
        AABB area = new AABB(getX() - RADIUS, getY() - 1.0, getZ() - RADIUS, getX() + RADIUS, getY() + 3.0, getZ() + RADIUS);
        for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, area, living -> SuperiorUm.isFoe(player, living))) {
            living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SLOW_TICKS, 1, false, true, true), player);
        }
    }

    // Os esporos carmesim boiando sobre o desenho e o sangue subindo dos seis olhos
    private void particles(ServerLevel level, int age) {
        if (age % 4 != 0 || age > LIFETIME - FADE_TICKS / 2) {
            return;
        }
        ParticleBatch batch = new ParticleBatch(level);
        for (int i = 0; i < 6; i++) {
            double angle = Math.toRadians(i * 60.0);
            double x = getX() + Math.cos(angle) * 2.95;
            double z = getZ() + Math.sin(angle) * 2.95;
            batch.add(SuperiorUm.BLOOD_DUST, x, getY() + 0.15, z, 1, 0.08, 0.05, 0.08, 0.0);
        }
        batch.add(ParticleTypes.CRIMSON_SPORE, getX(), getY() + 0.6, getZ(), 3, RADIUS * 0.6, 0.4, RADIUS * 0.6, 0.0);
        batch.send();
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(RADIUS + 1.0, 4.0, RADIUS + 1.0);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 160.0 * 160.0;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
