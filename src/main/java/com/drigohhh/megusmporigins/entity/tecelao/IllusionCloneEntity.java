package com.drigohhh.megusmporigins.entity.tecelao;

import com.drigohhh.megusmporigins.entity.PlayerLookalike;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.tecelao.TecelaoRegistry;
import com.drigohhh.megusmporigins.tecelao.DuplicateProjection;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// A duplicata da Projeção de Duplicatas. Fica parada, sempre olhando para a direção em que nasceu (o contrário de para
// onde o Tecelão olhava), segurando cópias do que ele vestia e segurava. A cada M1 do dono ela golpeia para frente:
// acerta a primeira criatura à sua frente dentro do alcance do item que segura, sempre com 2 de dano.
// Some com 2 golpes de qualquer mob ou jogador. A vida, a recarga e a troca de lugar ficam em DuplicateProjection.
// No cliente, IllusionCloneRenderer a desenha como o próprio dono (skin, camadas e modelo).
public class IllusionCloneEntity extends LivingEntity implements PlayerLookalike {
    public static final int HITS_TO_BREAK = 2;
    public static final float STRIKE_DAMAGE = 2.0f;
    // Mesmo intervalo da invulnerabilidade vanilla: golpes mais próximos que isso contam como um só
    private static final int HIT_INTERVAL_TICKS = 10;
    // Folga em volta da caixa do alvo: a duplicata não mira, então o golpe "varre" um pouco para os lados
    private static final double STRIKE_MARGIN = 0.3;
    // Alturas (a partir dos pés) de onde saem os golpes, para acertar de galinhas a endermen
    private static final double[] STRIKE_HEIGHTS = {0.3, 0.9, 1.5};

    private static final EntityDataAccessor<Optional<UUID>> DATA_OWNER =
            SynchedEntityData.defineId(IllusionCloneEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<String> DATA_OWNER_NAME =
            SynchedEntityData.defineId(IllusionCloneEntity.class, EntityDataSerializers.STRING);
    // Camadas da skin (chapéu, jaqueta, mangas...) e mão principal do dono, para a duplicata ficar igual a ele
    private static final EntityDataAccessor<Byte> DATA_MODEL_PARTS =
            SynchedEntityData.defineId(IllusionCloneEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> DATA_LEFT_HANDED =
            SynchedEntityData.defineId(IllusionCloneEntity.class, EntityDataSerializers.BOOLEAN);

    private final NonNullList<ItemStack> handItems = NonNullList.withSize(2, ItemStack.EMPTY);
    private final NonNullList<ItemStack> armorItems = NonNullList.withSize(4, ItemStack.EMPTY);
    // Só no servidor
    private double reach;
    private int hitsTaken;
    // Ticks até poder contar outro golpe recebido
    private int hitCooldown;
    private final Map<UUID, Long> lastStrikes = new HashMap<>();

    public IllusionCloneEntity(EntityType<? extends IllusionCloneEntity> type, Level level) {
        super(type, level);
        this.reach = Attributes.ENTITY_INTERACTION_RANGE.value().getDefaultValue();
    }

    public static IllusionCloneEntity create(ServerPlayer owner, Vec3 pos, float yRot) {
        IllusionCloneEntity clone = new IllusionCloneEntity(TecelaoRegistry.ILLUSION_CLONE.get(), owner.level());
        clone.moveTo(pos.x, pos.y, pos.z, yRot, 0);
        clone.lockRotation();
        clone.entityData.set(DATA_OWNER, Optional.of(owner.getUUID()));
        clone.entityData.set(DATA_OWNER_NAME, owner.getGameProfile().getName());
        clone.entityData.set(DATA_LEFT_HANDED, owner.getMainArm() == HumanoidArm.LEFT);
        byte parts = 0;
        for (PlayerModelPart part : PlayerModelPart.values()) {
            if (owner.isModelPartShown(part)) {
                parts |= (byte) part.getMask();
            }
        }
        clone.entityData.set(DATA_MODEL_PARTS, parts);
        // Cópias só para aparência: a duplicata nunca derruba nada, só some
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            clone.setItemSlot(slot, owner.getItemBySlot(slot).copy());
        }
        clone.reach = reachOf(clone.getMainHandItem());
        return clone;
    }

    // Alcance de um jogador comum (3 blocos) com os modificadores de alcance do item na mão principal
    private static double reachOf(ItemStack stack) {
        AttributeInstance range = new AttributeInstance(Attributes.ENTITY_INTERACTION_RANGE, instance -> {});
        stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.value() == Attributes.ENTITY_INTERACTION_RANGE.value() && !range.hasModifier(modifier.id())) {
                range.addTransientModifier(modifier);
            }
        });
        return range.getValue();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_OWNER, Optional.empty());
        builder.define(DATA_OWNER_NAME, "");
        builder.define(DATA_MODEL_PARTS, (byte) 0);
        builder.define(DATA_LEFT_HANDED, false);
    }

    @Nullable
    @Override
    public UUID getOwnerUUID() {
        return entityData.get(DATA_OWNER).orElse(null);
    }

    @Override
    public boolean isModelPartShown(PlayerModelPart part) {
        return (entityData.get(DATA_MODEL_PARTS) & part.getMask()) == part.getMask();
    }

    @Override
    public void tick() {
        super.tick();
        // LivingEntity sozinha não anda a animação do golpe (quem faz isso são Mob e Player)
        updateSwingTime();
        lockRotation();
        if (hitCooldown > 0) {
            hitCooldown--;
        }
        if (!level().isClientSide && !DuplicateProjection.isActive(this)) {
            discard();
        }
    }

    // Nunca gira: cabeça e corpo ficam presos na direção em que ela nasceu
    private void lockRotation() {
        setXRot(0);
        xRotO = 0;
        yRotO = getYRot();
        yHeadRot = yHeadRotO = getYRot();
        yBodyRot = yBodyRotO = getYRot();
    }

    // M1 do dono: golpeia para frente e acerta a primeira criatura no caminho, dentro do alcance do item
    public void strike(ServerPlayer owner) {
        swing(InteractionHand.MAIN_HAND, true);
        LivingEntity target = findStrikeTarget(owner);
        if (target == null) {
            return;
        }
        long now = level().getGameTime();
        Long last = lastStrikes.get(target.getUUID());
        if (last != null && now - last < HIT_INTERVAL_TICKS) {
            return;
        }

        // O golpe da duplicata não usa nem dá a invulnerabilidade pós-dano do alvo: assim ele não é engolido pelo
        // golpe do dono no mesmo alvo (nem engole o próximo). O limite de 1 golpe a cada 0,5s por alvo fica acima.
        DamageSource source = new DamageSource(level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(DamageTypes.PLAYER_ATTACK), this, owner);
        int invulnerableTime = target.invulnerableTime;
        target.invulnerableTime = 0;
        boolean hurt = target.hurt(source, STRIKE_DAMAGE);
        target.invulnerableTime = invulnerableTime;
        if (!hurt) {
            return;
        }
        lastStrikes.put(target.getUUID(), now);
        lastStrikes.values().removeIf(time -> now - time >= HIT_INTERVAL_TICKS);

        ServerLevel level = (ServerLevel) level();
        level.sendParticles(ParticleTypes.ENCHANTED_HIT, target.getX(), target.getY(0.5), target.getZ(),
                8, 0.25, 0.3, 0.25, 0.2);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 1.0f, 1.0f);
    }

    @Nullable
    private LivingEntity findStrikeTarget(ServerPlayer owner) {
        Vec3 forward = Vec3.directionFromRotation(0, getYRot());
        AABB area = getBoundingBox().expandTowards(forward.scale(reach)).inflate(STRIKE_MARGIN + 0.5);
        var candidates = level().getEntitiesOfClass(LivingEntity.class, area, entity -> entity != this
                && !MediadorAllies.isAlly(owner, entity) && entity.isAlive() && entity.isPickable()
                && !entity.isSpectator());

        LivingEntity closest = null;
        double closestDistance = Double.MAX_VALUE;
        for (double height : STRIKE_HEIGHTS) {
            Vec3 from = position().add(0, height, 0);
            Vec3 to = from.add(forward.scale(reach));
            // Paredes bloqueiam o golpe
            HitResult wall = level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            double limit = wall.getType() == HitResult.Type.MISS ? reach : from.distanceTo(wall.getLocation());
            for (LivingEntity entity : candidates) {
                Optional<Vec3> hit = entity.getBoundingBox().inflate(STRIKE_MARGIN).clip(from, to);
                if (hit.isPresent()) {
                    double distance = from.distanceTo(hit.get());
                    if (distance <= limit && distance < closestDistance) {
                        closest = entity;
                        closestDistance = distance;
                    }
                }
            }
        }
        return closest;
    }

    // Só golpes de mobs e jogadores contam (inclusive flechas e outros projéteis deles); o dono não consegue bater nela.
    // Fogo, queda, afogamento e afins não fazem nada. Com 2 golpes ela se desfaz.
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || isRemoved()) {
            return false;
        }
        // /kill e o vazio
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            dissolve();
            return true;
        }
        // Bolas de neve e ovos (0 de dano) não contam
        if (!(source.getEntity() instanceof LivingEntity attacker) || attacker.getUUID().equals(getOwnerUUID())
                || amount <= 0) {
            return false;
        }
        if (hitCooldown > 0) {
            return false;
        }
        hitCooldown = HIT_INTERVAL_TICKS;
        level().broadcastDamageEvent(this, source);
        if (++hitsTaken >= HITS_TO_BREAK) {
            dissolve();
        }
        return true;
    }

    // Some num estalo de vidro e névoa esmeralda
    public void dissolve() {
        if (isRemoved()) {
            return;
        }
        if (level() instanceof ServerLevel level) {
            DuplicateProjection.spawnIllusionBurst(level, position(), 40);
            level.sendParticles(ParticleTypes.POOF, getX(), getY(1.0), getZ(), 12, 0.25, 0.5, 0.25, 0.02);
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.6f, 1.3f);
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.8f, 0.7f);
        }
        discard();
    }

    // Para quem olha (e para mods que mostram o nome da criatura), ela tem o nome do dono
    @Override
    protected Component getTypeName() {
        String name = entityData.get(DATA_OWNER_NAME);
        return name.isEmpty() ? super.getTypeName() : Component.literal(name);
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.PLAYER_HURT;
    }

    @Override
    public Iterable<ItemStack> getArmorSlots() {
        return armorItems;
    }

    @Override
    public ItemStack getItemBySlot(EquipmentSlot slot) {
        return switch (slot.getType()) {
            case HAND -> handItems.get(slot.getIndex());
            case HUMANOID_ARMOR -> armorItems.get(slot.getIndex());
            default -> ItemStack.EMPTY;
        };
    }

    // Sem o som de equipar do vanilla
    @Override
    public void setItemSlot(EquipmentSlot slot, ItemStack stack) {
        switch (slot.getType()) {
            case HAND -> handItems.set(slot.getIndex(), stack);
            case HUMANOID_ARMOR -> armorItems.set(slot.getIndex(), stack);
            default -> {}
        }
    }

    @Override
    public HumanoidArm getMainArm() {
        return entityData.get(DATA_LEFT_HANDED) ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
    }

    // Parada no lugar: não é empurrada nem sofre repulsão
    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void doPush(Entity entity) {}

    @Override
    public void knockback(double strength, double x, double z) {}

    // Na troca de lugar ela aparece de uma vez onde o Tecelão estava, em vez de deslizar até lá
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        if (position().distanceToSqr(x, y, z) > 4.0) {
            lerpSteps = 0;
            setPos(x, y, z);
            setOldPosAndRot();
            return;
        }
        super.lerpTo(x, y, z, yRot, xRot, steps);
    }

    // Não fica salva no mundo: se o chunk descarregar, ela some (e a recarga começa)
    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean isAffectedByPotions() {
        return false;
    }

    @Override
    protected void dropAllDeathLoot(ServerLevel level, DamageSource damageSource) {}

    // Para o desenho do cliente: o dono como Player, quando ele está carregado
    @Nullable
    public Player getOwnerIfLoaded() {
        UUID owner = getOwnerUUID();
        return owner == null ? null : level().getPlayerByUUID(owner);
    }
}
