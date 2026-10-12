package com.drigohhh.drismp.entity.monarca;

import com.drigohhh.drismp.monarca.Possession;
import com.drigohhh.drismp.network.SkillKeyPayload;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Posse do Absurdo: o raycast do NeoOrigins marca o conjurador com CASTER_TAG e invoca esta entidade nos pés do alvo.
// Enquanto a tecla da habilidade está segura (até 5s) a magia carrega em volta do conjurador, que fica lento.
// Ao soltar, vira um projétil que persegue o alvo; o dano dobra a cada segundo de carga.
// Se o alvo morrer logo depois do golpe, Possession o transforma em Orbe Espectral.
public class PossessionSpellEntity extends Entity {
    public static final String CASTER_TAG = "drismp_possessor";

    private static final int MAX_CHARGE_TICKS = 5 * 20;
    // Dano = BASE_DAMAGE * 2^segundos: 2 sem carga, 4 com 1s, 8 com 2s ... 64 com 5s
    private static final float BASE_DAMAGE = 2.0f;
    private static final double SPEED = 1.2;
    private static final int MAX_FLIGHT_TICKS = 5 * 20;
    private static final double MAX_TARGET_DISTANCE = 64;
    private static final double ORBIT_RADIUS = 0.9;

    // Magia carregando de cada jogador (só no servidor)
    private static final Map<UUID, PossessionSpellEntity> CHARGING = new HashMap<>();

    private Player caster;
    private LivingEntity target;
    private int chargeTicks;
    private boolean flying;
    private int flightTicks;

    public PossessionSpellEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            return;
        }

        if (this.caster == null && !bind()) {
            this.discard();
            return;
        }
        if (!this.caster.isAlive() || this.caster.level() != this.level()) {
            this.discard();
            return;
        }
        if (!this.target.isAlive() || this.target.level() != this.level()) {
            fizzle();
            return;
        }

        if (this.flying) {
            fly();
        } else {
            charge();
        }
    }

    private boolean bind() {
        this.caster = this.level().getNearestPlayer(this.getX(), this.getY(), this.getZ(), MAX_TARGET_DISTANCE,
                entity -> entity.getTags().contains(CASTER_TAG));
        if (this.caster == null) {
            return false;
        }
        this.caster.removeTag(CASTER_TAG);

        PossessionSpellEntity existing = CHARGING.get(this.caster.getUUID());
        if (existing != null && !existing.isRemoved()) {
            return false;
        }

        // Invocada no ponto em que o raycast acertou o alvo
        this.target = this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(0.5),
                        entity -> entity != this.caster && entity.isAlive())
                .stream()
                .min(Comparator.comparingDouble(this::distanceToSqr))
                .orElse(null);
        if (this.target == null) {
            return false;
        }

        CHARGING.put(this.caster.getUUID(), this);
        this.setPos(this.caster.getX(), this.caster.getY(), this.caster.getZ());
        playSound(SoundEvents.EVOKER_PREPARE_SUMMON, 1.0f, 0.7f);
        return true;
    }

    private void charge() {
        this.chargeTicks++;
        this.setPos(this.caster.getX(), this.caster.getY(), this.caster.getZ());
        this.caster.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 5, 2, false, false, true));

        spawnChargeParticles();
        if (this.chargeTicks % 5 == 0) {
            serverLevel().sendParticles(ParticleTypes.SCULK_SOUL,
                    this.target.getX(), this.target.getY() + this.target.getBbHeight() + 0.3, this.target.getZ(),
                    2, 0.2, 0.05, 0.2, 0.01);
        }
        if (this.chargeTicks % 20 == 0) {
            playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.0f, 0.5f + this.chargeTicks / 20 * 0.2f);
        }

        if (!SkillKeyPayload.isHeld(this.caster) || this.chargeTicks >= MAX_CHARGE_TICKS) {
            launch();
        }
    }

    private void launch() {
        this.flying = true;
        CHARGING.remove(this.caster.getUUID(), this);
        this.setPos(this.caster.getX(), this.caster.getEyeY() - 0.2, this.caster.getZ());
        playSound(SoundEvents.ILLUSIONER_CAST_SPELL, 1.0f, 0.8f);
    }

    // Persegue o alvo em linha reta, atravessando blocos
    private void fly() {
        this.flightTicks++;
        Vec3 aim = this.target.position().add(0, this.target.getBbHeight() / 2, 0);
        Vec3 delta = aim.subtract(this.position());
        double distance = delta.length();

        if (distance <= SPEED + this.target.getBbWidth() / 2) {
            hit();
            return;
        }
        if (this.flightTicks > MAX_FLIGHT_TICKS || distance > MAX_TARGET_DISTANCE) {
            fizzle();
            return;
        }

        Vec3 from = this.position();
        Vec3 to = from.add(delta.scale(SPEED / distance));
        for (int i = 0; i < 3; i++) {
            Vec3 point = from.lerp(to, i / 3.0);
            serverLevel().sendParticles(ParticleTypes.SOUL_FIRE_FLAME, point.x, point.y, point.z, 1, 0.05, 0.05, 0.05, 0);
        }
        serverLevel().sendParticles(ParticleTypes.SCULK_SOUL, to.x, to.y, to.z, 1, 0.1, 0.1, 0.1, 0.01);
        this.setPos(to);
    }

    private void hit() {
        float seconds = Math.min(this.chargeTicks, MAX_CHARGE_TICKS) / 20.0f;
        float damage = BASE_DAMAGE * (float) Math.pow(2, seconds);

        Possession.mark(this.target, this.caster);
        this.target.hurt(this.level().damageSources().indirectMagic(this, this.caster), damage);

        serverLevel().sendParticles(ParticleTypes.SOUL, this.target.getX(), this.target.getY() + this.target.getBbHeight() / 2,
                this.target.getZ(), 20 + (int) seconds * 6, this.target.getBbWidth() / 2, this.target.getBbHeight() / 2,
                this.target.getBbWidth() / 2, 0.08);
        this.level().playSound(null, this.target.getX(), this.target.getY(), this.target.getZ(),
                SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 1.2f, 0.6f);
        this.discard();
    }

    private void fizzle() {
        serverLevel().sendParticles(ParticleTypes.SOUL, this.getX(), this.getY() + 0.5, this.getZ(), 8, 0.2, 0.2, 0.2, 0.02);
        playSound(SoundEvents.FIRE_EXTINGUISH, 0.6f, 1.2f);
        this.discard();
    }

    // Chamas de alma girando em volta do conjurador; mais chamas quanto mais carregada
    private void spawnChargeParticles() {
        int flames = 2 + this.chargeTicks / 20 * 2;
        double spin = this.chargeTicks * 0.3;
        double height = this.caster.getBbHeight() * 0.5;
        for (int i = 0; i < flames; i++) {
            double angle = spin + 2 * Math.PI * i / flames;
            serverLevel().sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                    this.getX() + ORBIT_RADIUS * Math.cos(angle),
                    this.getY() + height + 0.3 * Math.sin(angle * 2),
                    this.getZ() + ORBIT_RADIUS * Math.sin(angle),
                    1, 0, 0, 0, 0);
        }
    }

    // Usado pelo playSound do vanilla: os sons da magia tocam na categoria "Jogadores"
    @Override
    public SoundSource getSoundSource() {
        return SoundSource.PLAYERS;
    }

    private ServerLevel serverLevel() {
        return (ServerLevel) this.level();
    }

    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        if (this.caster != null) {
            CHARGING.remove(this.caster.getUUID(), this);
        }
    }

    // A magia é temporária: não fica salva no mundo
    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
