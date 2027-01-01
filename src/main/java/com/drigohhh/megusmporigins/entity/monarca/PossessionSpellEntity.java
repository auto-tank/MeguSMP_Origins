package com.drigohhh.megusmporigins.entity.monarca;

import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.monarca.Possession;
import com.drigohhh.megusmporigins.monarca.PossessionCaster;
import com.drigohhh.megusmporigins.monarca.PossessionHud;
import com.drigohhh.megusmporigins.network.PossessionHudPayload;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Posse do Absurdo: PossessionCaster faz o raycast e cria esta entidade já ligada ao conjurador e ao alvo.
// Um aperto da tecla começa a canalizar (até 10s) em volta do conjurador, que fica lento; um novo aperto solta a magia
// (no máximo ela solta sozinha) e ela vira um projétil que persegue o alvo. Qualquer dano no conjurador interrompe.
// A recarga de 20s começa no disparo ou na interrupção por dano; se o alvo morrer ou sair do alcance durante a
// canalização, a recarga é só a curta (2s). Se o alvo morrer logo depois do golpe, Possession o transforma em orbe.
public class PossessionSpellEntity extends Entity {
    public static final int MAX_CHARGE_TICKS = 10 * 20;
    // Dano exponencial de 2 (toque rápido) até 30 (10s), quase parado no começo e disparando por volta dos 7s:
    // 2 + 28 × (e^(K × carga/10s) − 1) / (e^K − 1). Com K = 5: 5s → 4,1 | 7s → 8,1 | 8s → 12,2 | 9s → 18,9 | 10s → 30.
    // K maior empurra a subida para mais perto dos 10s; menor, para mais cedo.
    private static final float MIN_DAMAGE = 2.0f;
    private static final float MAX_DAMAGE = 30.0f;
    private static final double CURVE_STEEPNESS = 5.0;
    private static final double SPEED = 1.2;
    private static final int MAX_FLIGHT_TICKS = 5 * 20;
    private static final double MAX_TARGET_DISTANCE = 64;
    private static final double ORBIT_RADIUS = 0.9;

    // Magia canalizando de cada jogador (só no servidor)
    private static final Map<UUID, PossessionSpellEntity> CHARGING = new HashMap<>();

    private ServerPlayer caster;
    private LivingEntity target;
    private int chargeTicks;
    private boolean flying;
    private int flightTicks;
    // Apertos de tecla de habilidade (SkillKeyPayload) quando a canalização começou: só um aperto novo solta a magia.
    // Segurar a tecla gera repetições do teclado que o NeoOrigins também entende como ativação, e elas não contam.
    private int pressesAtStart;

    public PossessionSpellEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    // Usado também pelo HUD do cliente para mostrar o dano da carga atual
    public static float damageFor(int chargeTicks) {
        double progress = Math.min(chargeTicks, MAX_CHARGE_TICKS) / (double) MAX_CHARGE_TICKS;
        double curve = Math.expm1(CURVE_STEEPNESS * progress) / Math.expm1(CURVE_STEEPNESS);
        return MIN_DAMAGE + (MAX_DAMAGE - MIN_DAMAGE) * (float) curve;
    }

    public static void start(ServerPlayer caster, LivingEntity target) {
        PossessionSpellEntity spell = new PossessionSpellEntity(MonarcaRegistry.POSSESSION_SPELL.get(), caster.level());
        spell.caster = caster;
        spell.target = target;
        spell.pressesAtStart = SkillKeyPayload.presses(caster);
        spell.setPos(caster.getX(), caster.getY(), caster.getZ());
        if (!caster.level().addFreshEntity(spell)) {
            return;
        }
        CHARGING.put(caster.getUUID(), spell);
        spell.playSound(SoundEvents.EVOKER_PREPARE_SUMMON, 1.0f, 0.7f);
        PossessionHudPayload.send(caster, PossessionHud.CHARGING, MAX_CHARGE_TICKS);
    }

    public static boolean isCharging(Player player) {
        PossessionSpellEntity spell = CHARGING.get(player.getUUID());
        return spell != null && !spell.isRemoved();
    }

    // A tecla da Posse foi apertada de novo durante a canalização: solta a magia, se for um aperto novo de verdade
    public static void release(Player player) {
        PossessionSpellEntity spell = CHARGING.get(player.getUUID());
        if (spell != null && !spell.isRemoved() && !spell.flying
                && SkillKeyPayload.presses(player) > spell.pressesAtStart) {
            spell.launch();
        }
    }

    // O conjurador sofreu dano: a canalização se perde e a recarga começa (em remove)
    public static void interrupt(Player player) {
        PossessionSpellEntity spell = CHARGING.get(player.getUUID());
        if (spell != null && !spell.isRemoved()) {
            player.displayClientMessage(Component.literal("A Posse do Absurdo foi interrompida!"), true);
            spell.fizzle();
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            return;
        }

        // Sem conjurador (por exemplo, criada com /summon): não faz nada
        if (this.caster == null || !this.caster.isAlive() || this.caster.level() != this.level()) {
            this.discard();
            return;
        }
        if (!this.flying && targetLost(PossessionCaster.RANGE)) {
            // Não é culpa do conjurador: recarga curta, a mesma de apertar sem mirar em ninguém
            CHARGING.remove(this.caster.getUUID(), this);
            PossessionCaster.startCooldown(this.caster, PossessionCaster.MISS_COOLDOWN_TICKS);
            fizzle();
            return;
        }
        // Em voo a recarga de 20s já começou no disparo; a distância do projétil até o alvo é checada em fly()
        if (this.flying && (!this.target.isAlive() || this.target.level() != this.level())) {
            fizzle();
            return;
        }

        if (this.flying) {
            fly();
        } else {
            charge();
        }
    }

    // Alvo morreu, mudou de dimensão ou se afastou demais do conjurador
    private boolean targetLost(double range) {
        return !this.target.isAlive() || this.target.level() != this.level()
                || this.target.distanceToSqr(this.caster) > range * range;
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
            playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.0f, 0.5f + this.chargeTicks / 20 * 0.1f);
        }

        if (this.chargeTicks >= MAX_CHARGE_TICKS) {
            launch();
        }
    }

    private void launch() {
        this.flying = true;
        CHARGING.remove(this.caster.getUUID(), this);
        PossessionCaster.startCooldown(this.caster, PossessionCaster.COOLDOWN_TICKS);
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
        ParticleBatch batch = new ParticleBatch(serverLevel());
        for (int i = 0; i < 3; i++) {
            Vec3 point = from.lerp(to, i / 3.0);
            batch.add(ParticleTypes.SOUL_FIRE_FLAME, point.x, point.y, point.z, 1, 0.05, 0.05, 0.05, 0);
        }
        batch.add(ParticleTypes.SCULK_SOUL, to.x, to.y, to.z, 1, 0.1, 0.1, 0.1, 0.01);
        batch.send();
        this.setPos(to);
    }

    private void hit() {
        // Virou aliado com a magia já no ar
        if (MediadorAllies.isAlly(this.caster, this.target)) {
            fizzle();
            return;
        }
        float damage = damageFor(this.chargeTicks);

        Possession.mark(this.target, this.caster);
        this.target.hurt(this.level().damageSources().indirectMagic(this, this.caster), damage);

        serverLevel().sendParticles(ParticleTypes.SOUL, this.target.getX(), this.target.getY() + this.target.getBbHeight() / 2,
                this.target.getZ(), 20 + this.chargeTicks / 10 * 3, this.target.getBbWidth() / 2, this.target.getBbHeight() / 2,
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
        int flames = 2 + this.chargeTicks / 20;
        double spin = this.chargeTicks * 0.3;
        double height = this.caster.getBbHeight() * 0.5;
        ParticleBatch batch = new ParticleBatch(serverLevel());
        for (int i = 0; i < flames; i++) {
            double angle = spin + 2 * Math.PI * i / flames;
            batch.add(ParticleTypes.SOUL_FIRE_FLAME,
                    this.getX() + ORBIT_RADIUS * Math.cos(angle),
                    this.getY() + height + 0.3 * Math.sin(angle * 2),
                    this.getZ() + ORBIT_RADIUS * Math.sin(angle),
                    1, 0, 0, 0, 0);
        }
        batch.send();
    }

    // Usado pelo playSound do vanilla: os sons da magia tocam na categoria "Jogadores"
    @Override
    public SoundSource getSoundSource() {
        return SoundSource.PLAYERS;
    }

    private ServerLevel serverLevel() {
        return (ServerLevel) this.level();
    }

    // Se a canalização acabar sem disparo (dano, alvo morto, conjurador morto ou em outra dimensão), a recarga começa aqui
    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        if (this.caster != null && CHARGING.remove(this.caster.getUUID(), this)) {
            PossessionCaster.startCooldown(this.caster, PossessionCaster.COOLDOWN_TICKS);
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
