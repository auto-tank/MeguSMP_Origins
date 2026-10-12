package com.drigohhh.drismp.monarca;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.item.monarca.SpectralOrbItem;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobSplitEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

// Espectros da Utopia Assombrada: o mob do orbe volta com a IA original dele (o esqueleto atira, a aranha pula...),
// mas só escolhe como alvo quem ataca o dono ou quem o dono ataca, e segue o dono.
// Espectros são temporários: não deixam drops nem XP, não se dividem, não se convertem e somem com o tempo,
// se o dono morrer, sair do servidor ou trocar de dimensão.
@EventBusSubscriber(modid = DriSMP.MODID)
public final class Spectres {
    public static final int MAX_ACTIVE = 4;
    private static final int LIFETIME_TICKS = 60 * 20;
    private static final double FOLLOW_DISTANCE = 6;
    private static final double LEASH_DISTANCE = 16;
    private static final double TELEPORT_DISTANCE = 24;
    private static final double TARGET_RANGE = 32;
    // Quanto tempo depois de um golpe o dono ainda "está em combate" com aquele alvo
    private static final int COMBAT_MEMORY_TICKS = 100;

    // Marca salva no mob: se o mundo salvar um espectro, ele é descartado ao carregar
    private static final String KEY_OWNER = "drismp_spectre_owner";

    private record Spectre(Mob mob, ServerPlayer owner, @Nullable UUID beastId, long expiresAt) {}

    // Espectros vivos, pelo UUID do mob (só no servidor)
    private static final Map<UUID, Spectre> ACTIVE = new HashMap<>();

    private Spectres() {}

    public static void summon(ServerPlayer owner, ItemStack orb) {
        CompoundTag beast = SpectralOrbItem.beast(orb);
        UUID beastId = SpectralOrbItem.beastId(orb);
        if (beast == null || beastId == null) {
            owner.displayClientMessage(Component.literal("Este orbe está vazio."), true);
            return;
        }
        if (findBeast(beastId) != null) {
            owner.displayClientMessage(orb.getHoverName().copy().append(" já está lutando ao seu lado."), true);
            return;
        }
        if (countBeasts(owner) >= MAX_ACTIVE) {
            owner.displayClientMessage(Component.literal("Você já tem " + MAX_ACTIVE + " bestas em campo."), true);
            return;
        }

        ServerLevel level = owner.serverLevel();
        if (!(EntityType.create(beast, level).orElse(null) instanceof Mob mob)) {
            owner.displayClientMessage(Component.literal("A besta deste orbe não pode mais ser invocada."), true);
            return;
        }

        Vec3 look = owner.getLookAngle().multiply(1, 0, 1).normalize().scale(1.5);
        mob.moveTo(owner.getX() + look.x, owner.getY(), owner.getZ() + look.z, owner.getYRot(), 0);
        bind(mob, owner, beastId);
        if (!level.addFreshEntity(mob)) {
            ACTIVE.remove(mob.getUUID());
            owner.displayClientMessage(Component.literal("A besta não conseguiu atravessar para este mundo."), true);
            return;
        }

        level.sendParticles(ParticleTypes.SOUL, mob.getX(), mob.getY() + mob.getBbHeight() / 2, mob.getZ(),
                30, mob.getBbWidth() / 2, mob.getBbHeight() / 2, mob.getBbWidth() / 2, 0.05);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.EVOKER_PREPARE_SUMMON, SoundSource.PLAYERS, 1.0f, 0.8f);
    }

    // Some com o espectro de uma besta (quando o orbe sai da Utopia)
    public static void dismiss(@Nullable UUID beastId) {
        Spectre spectre = beastId == null ? null : findBeast(beastId);
        if (spectre != null) {
            vanish(spectre.mob());
            ACTIVE.remove(spectre.mob().getUUID());
        }
    }

    public static boolean isInField(@Nullable UUID beastId) {
        return beastId != null && findBeast(beastId) != null;
    }

    // Só no servidor: no singleplayer o cliente roda em outra thread e não pode mexer em ACTIVE
    public static boolean isSpectre(Entity entity) {
        if (entity.level().isClientSide) {
            return false;
        }
        return ACTIVE.containsKey(entity.getUUID()) || entity.getPersistentData().contains(KEY_OWNER);
    }

    private static void bind(Mob mob, ServerPlayer owner, @Nullable UUID beastId) {
        mob.getPersistentData().putUUID(KEY_OWNER, owner.getUUID());
        mob.setGlowingTag(true);
        mob.setCanPickUpLoot(false);
        mob.setPersistenceRequired();
        // Zumbis espectrais não chamam reforços (que seriam zumbis de verdade)
        AttributeInstance reinforcements = mob.getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE);
        if (reinforcements != null) {
            reinforcements.setBaseValue(0);
        }

        // Troca só a escolha de alvo; os goals de ataque e movimento do mob continuam os originais
        mob.targetSelector.removeAllGoals(goal -> true);
        mob.targetSelector.addGoal(1, new DefendOwnerGoal(mob, owner));
        mob.goalSelector.addGoal(0, new FollowOwnerGoal(mob, owner));
        mob.setTarget(null);

        ACTIVE.put(mob.getUUID(), new Spectre(mob, owner, beastId, owner.level().getGameTime() + LIFETIME_TICKS));
    }

    @Nullable
    private static Spectre findBeast(UUID beastId) {
        for (Spectre spectre : ACTIVE.values()) {
            if (beastId.equals(spectre.beastId()) && spectre.mob().isAlive()) {
                return spectre;
            }
        }
        return null;
    }

    private static int countBeasts(ServerPlayer owner) {
        int count = 0;
        for (Spectre spectre : ACTIVE.values()) {
            if (spectre.owner() == owner && spectre.beastId() != null && spectre.mob().isAlive()) {
                count++;
            }
        }
        return count;
    }

    // Dono do espectro (ou do vex de um evocador espectral); null se a entidade não for espectro. Só no servidor.
    @Nullable
    public static ServerPlayer ownerOf(@Nullable Entity entity) {
        Spectre spectre = entity == null ? null : ACTIVE.get(entity.getUUID());
        return spectre == null ? null : spectre.owner();
    }

    // O dono e os espectros dele nunca se machucam nem se escolhem como alvo.
    // Pelo menos um dos dois precisa ser espectro: dano do jogador nele mesmo continua normal.
    private static boolean areAllies(Entity a, @Nullable Entity b) {
        if (b == null || a.level().isClientSide) {
            return false;
        }
        ServerPlayer spectreOwnerA = ownerOf(a);
        ServerPlayer spectreOwnerB = ownerOf(b);
        if (spectreOwnerA == null && spectreOwnerB == null) {
            return false;
        }
        ServerPlayer ownerA = spectreOwnerA != null ? spectreOwnerA : a instanceof ServerPlayer player ? player : null;
        ServerPlayer ownerB = spectreOwnerB != null ? spectreOwnerB : b instanceof ServerPlayer player ? player : null;
        return ownerA != null && ownerA == ownerB;
    }

    private static void vanish(Mob mob) {
        if (mob.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.SOUL, mob.getX(), mob.getY() + mob.getBbHeight() / 2, mob.getZ(),
                    20, mob.getBbWidth() / 2, mob.getBbHeight() / 2, mob.getBbWidth() / 2, 0.03);
            level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.0f, 0.8f);
        }
        mob.discard();
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        Iterator<Spectre> it = ACTIVE.values().iterator();
        while (it.hasNext()) {
            Spectre spectre = it.next();
            Mob mob = spectre.mob();
            ServerPlayer owner = spectre.owner();

            if (mob.isRemoved() || !mob.isAlive()) {
                it.remove();
                continue;
            }
            if (owner.isRemoved() || !owner.isAlive() || owner.level() != mob.level()
                    || mob.level().getGameTime() >= spectre.expiresAt()) {
                vanish(mob);
                it.remove();
                continue;
            }

            if (mob.distanceToSqr(owner) > TELEPORT_DISTANCE * TELEPORT_DISTANCE) {
                mob.getNavigation().stop();
                mob.teleportTo(owner.getX(), owner.getY(), owner.getZ());
            }
            LivingEntity target = mob.getTarget();
            if (target != null && (!target.isAlive() || areAllies(mob, target))) {
                mob.setTarget(null);
            }
            if (mob.tickCount % 4 == 0) {
                ((ServerLevel) mob.level()).sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                        mob.getX(), mob.getY() + mob.getBbHeight() * 0.5, mob.getZ(),
                        1, mob.getBbWidth() / 3, mob.getBbHeight() / 3, mob.getBbWidth() / 3, 0.01);
            }
        }
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        Entity entity = event.getEntity();
        // Sobra de um espectro salvo no mundo (servidor caiu, chunk descarregou...)
        if (event.loadedFromDisk() && entity.getPersistentData().contains(KEY_OWNER)) {
            event.setCanceled(true);
            return;
        }
        // Vexes invocados por um evocador espectral lutam do mesmo lado, sem contar no limite
        if (entity instanceof Vex vex && !ACTIVE.containsKey(vex.getUUID())) {
            ServerPlayer owner = ownerOf(vex.getOwner());
            if (owner != null) {
                bind(vex, owner, null);
            }
        }
    }

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (areAllies(event.getEntity(), event.getSource().getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        if (isSpectre(event.getEntity()) && areAllies(event.getEntity(), event.getNewAboutToBeSetTarget())) {
            event.setNewAboutToBeSetTarget(null);
        }
    }

    @SubscribeEvent
    public static void onDrops(LivingDropsEvent event) {
        if (isSpectre(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onExperienceDrop(LivingExperienceDropEvent event) {
        if (isSpectre(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    // Slimes e magma cubes espectrais não se dividem em mobs de verdade
    @SubscribeEvent
    public static void onSplit(MobSplitEvent event) {
        if (isSpectre(event.getParent())) {
            event.setCanceled(true);
        }
    }

    // Zumbi virando afogado, esqueleto virando stray etc. criariam um mob de verdade
    @SubscribeEvent
    public static void onConversion(LivingConversionEvent.Pre event) {
        if (isSpectre(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (isSpectre(event.getTarget())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (isSpectre(event.getTarget())) {
            event.setCanceled(true);
        }
    }

    // Some com os espectros antes do mundo ser salvo
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        ACTIVE.values().forEach(spectre -> spectre.mob().discard());
        ACTIVE.clear();
    }

    // Escolhe como alvo quem atacou o dono, quem o dono atacou ou quem atacou o próprio espectro
    private static class DefendOwnerGoal extends Goal {
        private final Mob mob;
        private final Player owner;
        private LivingEntity candidate;

        DefendOwnerGoal(Mob mob, Player owner) {
            this.mob = mob;
            this.owner = owner;
            this.setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            if (this.mob.tickCount % 10 != 0) {
                return false;
            }
            this.candidate = pick();
            return this.candidate != null && this.candidate != this.mob.getTarget();
        }

        @Override
        public boolean canContinueToUse() {
            return false;
        }

        @Override
        public void start() {
            this.mob.setTarget(this.candidate);
        }

        @Nullable
        private LivingEntity pick() {
            LivingEntity attacker = this.owner.getLastHurtByMob();
            if (isValid(attacker)) {
                return attacker;
            }
            LivingEntity attacked = this.owner.getLastHurtMob();
            if (this.owner.tickCount - this.owner.getLastHurtMobTimestamp() < COMBAT_MEMORY_TICKS && isValid(attacked)) {
                return attacked;
            }
            LivingEntity ownAttacker = this.mob.getLastHurtByMob();
            return isValid(ownAttacker) ? ownAttacker : null;
        }

        private boolean isValid(@Nullable LivingEntity target) {
            if (target == null || !target.isAlive() || target.level() != this.mob.level() || areAllies(this.mob, target)) {
                return false;
            }
            if (target instanceof Player player && (player.isCreative() || player.isSpectator())) {
                return false;
            }
            return this.mob.distanceToSqr(target) < TARGET_RANGE * TARGET_RANGE;
        }
    }

    // Volta para perto do dono quando fica longe (mais longe ainda se estiver lutando)
    private static class FollowOwnerGoal extends Goal {
        private final Mob mob;
        private final Player owner;

        FollowOwnerGoal(Mob mob, Player owner) {
            this.mob = mob;
            this.owner = owner;
            this.setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            double limit = this.mob.getTarget() == null ? FOLLOW_DISTANCE : LEASH_DISTANCE;
            return this.owner.isAlive() && this.owner.level() == this.mob.level()
                    && this.mob.distanceToSqr(this.owner) > limit * limit;
        }

        @Override
        public boolean canContinueToUse() {
            return this.owner.isAlive() && this.owner.level() == this.mob.level()
                    && this.mob.distanceToSqr(this.owner) > 3 * 3;
        }

        @Override
        public void start() {
            this.mob.getNavigation().moveTo(this.owner, 1.2);
        }

        @Override
        public void tick() {
            if (this.mob.tickCount % 10 == 0) {
                this.mob.getNavigation().moveTo(this.owner, 1.2);
            }
        }

        @Override
        public void stop() {
            this.mob.getNavigation().stop();
        }
    }
}
