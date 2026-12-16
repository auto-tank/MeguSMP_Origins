package com.drigohhh.megusmporigins.monarca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.compat.FtbTeamsCompat;
import com.drigohhh.megusmporigins.compat.SummonerCompat;
import com.drigohhh.megusmporigins.item.monarca.SpectralOrbItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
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
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Espectros da Utopia Assombrada: o mob do orbe volta com a IA original de luta dele (o esqueleto atira, a aranha
// pula...), mas escolhe alvos e segue o dono como um lobo domesticado: ataca quem atinge o dono, quem o dono atinge
// e quem atinge o próprio espectro. Nunca ataca o dono, os jogadores do time dele (FTB Teams) nem os espectros deles;
// o que um espectro invoca (vexes, os mortos do Necromante do Iron's Spells...) vira espectro também.
// Espectros são temporários: não deixam drops nem XP, não se dividem, não se convertem e somem com o tempo,
// se o dono morrer, sair do servidor ou trocar de dimensão.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Spectres {
    public static final int MAX_ACTIVE = 4;
    private static final int LIFETIME_TICKS = 60 * 20;

    // Marca salva no mob: se o mundo salvar um espectro, ele é descartado ao carregar
    private static final String KEY_OWNER = "megusmp_origins_spectre_owner";

    private record Spectre(Mob mob, ServerPlayer owner, @Nullable UUID beastId, long expiresAt) {}

    // Espectros vivos, pelo UUID do mob (só no servidor)
    private static final Map<UUID, Spectre> ACTIVE = new HashMap<>();
    // Invocações de espectros que viram espectro no próximo tick (ver onChangeTarget)
    private static final Set<Mob> PENDING_SUMMONS = new HashSet<>();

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
        // Enderman espectral sempre de mãos vazias (também limpa orbes capturados antes dessa regra)
        if (mob instanceof EnderMan enderman) {
            enderman.setCarriedBlock(null);
        }
        // Zumbis espectrais não chamam reforços (que seriam zumbis de verdade)
        AttributeInstance reinforcements = mob.getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE);
        if (reinforcements != null) {
            reinforcements.setBaseValue(0);
        }

        // Troca a escolha de alvo pela do lobo domesticado; os goals de ataque e movimento do mob continuam os originais
        mob.targetSelector.removeAllGoals(goal -> true);
        mob.targetSelector.addGoal(1, new OwnerHurtByTargetGoal(mob, owner));
        mob.targetSelector.addGoal(2, new OwnerHurtTargetGoal(mob, owner));
        mob.targetSelector.addGoal(3, new RetaliateGoal(mob, owner));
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

    // Dono de uma besta invocada de um orbe pela Utopia (vexes de evocador espectral não contam). Só no servidor.
    @Nullable
    public static ServerPlayer beastOwnerOf(@Nullable Entity entity) {
        Spectre spectre = entity == null ? null : ACTIVE.get(entity.getUUID());
        return spectre == null || spectre.beastId() == null ? null : spectre.owner();
    }

    // Dono do espectro (ou do vex de um evocador espectral); null se a entidade não for espectro. Só no servidor.
    @Nullable
    public static ServerPlayer ownerOf(@Nullable Entity entity) {
        Spectre spectre = entity == null ? null : ACTIVE.get(entity.getUUID());
        return spectre == null ? null : spectre.owner();
    }

    // O dono, os jogadores do time dele (FTB Teams, ver FtbTeamsCompat) e os espectros de todos eles nunca se machucam
    // nem se escolhem como alvo. Pelo menos um dos dois precisa ser espectro: dano entre jogadores continua normal.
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
        return ownerA != null && ownerB != null && FtbTeamsCompat.sameTeam(ownerA.getUUID(), ownerB.getUUID());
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
        if (!PENDING_SUMMONS.isEmpty()) {
            for (Mob mob : List.copyOf(PENDING_SUMMONS)) {
                if (mob.isAlive() && !mob.isRemoved()) {
                    bindSummon(mob);
                }
            }
            PENDING_SUMMONS.clear();
        }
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
        bindSummon(entity);
    }

    // O que um espectro invoca (vexes do evocador, os mortos do Necromante do Iron's Spells...) luta do mesmo lado, sem
    // contar no limite: vira espectro também. Na hora em que nasce ou, se o invocador ainda não estava marcado, na
    // primeira vez que escolhe um alvo
    private static void bindSummon(Entity entity) {
        if (entity instanceof Mob mob && !ACTIVE.containsKey(mob.getUUID())) {
            ServerPlayer owner = ownerOf(SummonerCompat.summonerOf(mob));
            if (owner != null) {
                bind(mob, owner, null);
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
        LivingEntity entity = event.getEntity();
        LivingEntity target = event.getNewAboutToBeSetTarget();
        if (entity.level().isClientSide) {
            return;
        }
        if (!isSpectre(entity) && entity instanceof Mob mob) {
            // Invocação de um espectro que ainda não virou espectro: vira no próximo tick (agora a IA dela está no meio
            // do tick e não pode ser trocada), e já não mira o lado do dono
            ServerPlayer owner = ownerOf(SummonerCompat.summonerOf(mob));
            if (owner != null) {
                PENDING_SUMMONS.add(mob);
                if (target != null && isOnSide(owner, target)) {
                    event.setNewAboutToBeSetTarget(null);
                }
            }
            return;
        }
        if (isSpectre(entity) && areAllies(entity, target)) {
            event.setNewAboutToBeSetTarget(null);
        }
    }

    // Do lado do dono: ele, os jogadores do time dele e os espectros de todos eles
    private static boolean isOnSide(ServerPlayer owner, Entity entity) {
        ServerPlayer other = ownerOf(entity);
        if (other == null && entity instanceof ServerPlayer player) {
            other = player;
        }
        return other != null && FtbTeamsCompat.sameTeam(owner.getUUID(), other.getUUID());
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

    // Enderman espectral não pega nem coloca blocos, para nunca voltar a segurar algo.
    // Só o enderman: creepers espectrais continuam quebrando blocos ao explodir, como antes.
    @SubscribeEvent
    public static void onMobGriefing(EntityMobGriefingEvent event) {
        if (event.getEntity() instanceof EnderMan && isSpectre(event.getEntity())) {
            event.setCanGrief(false);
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
        PENDING_SUMMONS.clear();
    }

    // A partir daqui, a IA é a do lobo domesticado do vanilla (Wolf, OwnerHurtByTargetGoal, OwnerHurtTargetGoal,
    // HurtByTargetGoal, FollowOwnerGoal e o teleporte do TamableAnimal), adaptada para qualquer Mob.
    // As classes do vanilla exigem TamableAnimal/PathfinderMob, por isso as versões abaixo.

    // Igual ao Wolf.wantsToAttack, menos a recusa a creepers e ghasts (espectros atacam os dois normalmente, por escolha)
    private static boolean wantsToAttack(LivingEntity target, Player owner, Mob mob) {
        if (target instanceof ArmorStand || areAllies(mob, target)) {
            return false;
        }
        return !(target instanceof Player player) || owner.canHarmPlayer(player);
    }

    // Mesmas regras do TargetingConditions.forCombat() do vanilla, menos o Mob.canAttackType, que proíbe todo mob de
    // mirar ghasts. Mob.canAttack já recusa jogadores em criativo/espectador e no pacífico; isAlliedTo cobre times.
    private static TargetingConditions combatConditions(Mob mob) {
        return TargetingConditions.forNonCombat()
                .selector(target -> mob.canAttack(target) && !mob.isAlliedTo(target));
    }

    // Prioridade 1: ataca quem atingiu o dono (OwnerHurtByTargetGoal)
    private static class OwnerHurtByTargetGoal extends TargetGoal {
        private final Player owner;
        private LivingEntity ownerLastHurtBy;
        private int timestamp;

        OwnerHurtByTargetGoal(Mob mob, Player owner) {
            super(mob, false);
            this.owner = owner;
            // Golpes de antes da invocação não contam
            this.timestamp = owner.getLastHurtByMobTimestamp();
            this.setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            this.ownerLastHurtBy = this.owner.getLastHurtByMob();
            return this.owner.getLastHurtByMobTimestamp() != this.timestamp
                    && this.canAttack(this.ownerLastHurtBy, combatConditions(this.mob))
                    && wantsToAttack(this.ownerLastHurtBy, this.owner, this.mob);
        }

        @Override
        public void start() {
            this.mob.setTarget(this.ownerLastHurtBy);
            this.timestamp = this.owner.getLastHurtByMobTimestamp();
            super.start();
        }
    }

    // Prioridade 2: ataca quem o dono atingiu (OwnerHurtTargetGoal)
    private static class OwnerHurtTargetGoal extends TargetGoal {
        private final Player owner;
        private LivingEntity ownerLastHurt;
        private int timestamp;

        OwnerHurtTargetGoal(Mob mob, Player owner) {
            super(mob, false);
            this.owner = owner;
            this.timestamp = owner.getLastHurtMobTimestamp();
            this.setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            this.ownerLastHurt = this.owner.getLastHurtMob();
            return this.owner.getLastHurtMobTimestamp() != this.timestamp
                    && this.canAttack(this.ownerLastHurt, combatConditions(this.mob))
                    && wantsToAttack(this.ownerLastHurt, this.owner, this.mob);
        }

        @Override
        public void start() {
            this.mob.setTarget(this.ownerLastHurt);
            this.timestamp = this.owner.getLastHurtMobTimestamp();
            super.start();
        }
    }

    // Prioridade 3: revida quem atingiu o próprio espectro (HurtByTargetGoal, que no vanilla só aceita PathfinderMob)
    private static class RetaliateGoal extends TargetGoal {
        private final Player owner;
        private int timestamp;

        RetaliateGoal(Mob mob, Player owner) {
            super(mob, true);
            this.owner = owner;
            this.setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            LivingEntity attacker = this.mob.getLastHurtByMob();
            return this.mob.getLastHurtByMobTimestamp() != this.timestamp
                    && this.canAttack(attacker, combatConditions(this.mob).ignoreLineOfSight().ignoreInvisibilityTesting())
                    && wantsToAttack(attacker, this.owner, this.mob);
        }

        @Override
        public void start() {
            this.mob.setTarget(this.mob.getLastHurtByMob());
            this.targetMob = this.mob.getTarget();
            this.timestamp = this.mob.getLastHurtByMobTimestamp();
            this.unseenMemoryTicks = 300;
            super.start();
        }
    }

    // Segue o dono (FollowOwnerGoal do lobo: começa a 10 blocos, para a 2, teleporta a partir de 24;
    // o lobo teleporta a partir de 12, mas 24 deixa o espectro andar mais antes de "pular" até o dono).
    // No lobo, o ataque tem prioridade maior que seguir; aqui os goals de ataque são os do próprio mob e cada mob usa
    // uma prioridade diferente, então o equivalente é: enquanto houver alvo vivo, o espectro luta em vez de seguir.
    private static class FollowOwnerGoal extends Goal {
        private static final float START_DISTANCE = 10.0f;
        private static final float STOP_DISTANCE = 2.0f;
        private static final double TELEPORT_DISTANCE_SQR = 24.0 * 24.0;
        private static final double SPEED = 1.0;

        private final Mob mob;
        private final Player owner;
        private int timeToRecalcPath;
        private float oldWaterCost;

        FollowOwnerGoal(Mob mob, Player owner) {
            this.mob = mob;
            this.owner = owner;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return !isFighting() && !unableToMoveToOwner()
                    && this.mob.distanceToSqr(this.owner) >= START_DISTANCE * START_DISTANCE;
        }

        @Override
        public boolean canContinueToUse() {
            return !this.mob.getNavigation().isDone() && !isFighting() && !unableToMoveToOwner()
                    && this.mob.distanceToSqr(this.owner) > STOP_DISTANCE * STOP_DISTANCE;
        }

        @Override
        public void start() {
            this.timeToRecalcPath = 0;
            this.oldWaterCost = this.mob.getPathfindingMalus(PathType.WATER);
            this.mob.setPathfindingMalus(PathType.WATER, 0.0f);
        }

        @Override
        public void stop() {
            this.mob.getNavigation().stop();
            this.mob.setPathfindingMalus(PathType.WATER, this.oldWaterCost);
        }

        @Override
        public void tick() {
            boolean teleport = this.mob.distanceToSqr(this.owner) >= TELEPORT_DISTANCE_SQR;
            if (!teleport) {
                this.mob.getLookControl().setLookAt(this.owner, 10.0f, this.mob.getMaxHeadXRot());
            }
            if (--this.timeToRecalcPath <= 0) {
                this.timeToRecalcPath = this.adjustedTickDelay(10);
                if (teleport) {
                    teleportAroundOwner();
                } else {
                    this.mob.getNavigation().moveTo(this.owner, SPEED);
                }
            }
        }

        private boolean isFighting() {
            LivingEntity target = this.mob.getTarget();
            return target != null && target.isAlive();
        }

        private boolean unableToMoveToOwner() {
            return !this.owner.isAlive() || this.owner.level() != this.mob.level() || this.owner.isSpectator()
                    || this.mob.isPassenger() || this.mob.mayBeLeashed();
        }

        // TamableAnimal.teleportToAroundBlockPos: 10 tentativas num anel de 2 a 3 blocos em volta do dono
        private void teleportAroundOwner() {
            BlockPos center = this.owner.blockPosition();
            RandomSource random = this.mob.getRandom();
            for (int i = 0; i < 10; i++) {
                int dx = random.nextIntBetweenInclusive(-3, 3);
                int dz = random.nextIntBetweenInclusive(-3, 3);
                if (Math.abs(dx) >= 2 || Math.abs(dz) >= 2) {
                    int dy = random.nextIntBetweenInclusive(-1, 1);
                    if (maybeTeleportTo(center.offset(dx, dy, dz))) {
                        return;
                    }
                }
            }
        }

        private boolean maybeTeleportTo(BlockPos pos) {
            if (WalkNodeEvaluator.getPathTypeStatic(this.mob, pos) != PathType.WALKABLE
                    || this.mob.level().getBlockState(pos.below()).getBlock() instanceof LeavesBlock
                    || !this.mob.level().noCollision(this.mob, this.mob.getBoundingBox().move(pos.subtract(this.mob.blockPosition())))) {
                return false;
            }
            this.mob.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, this.mob.getYRot(), this.mob.getXRot());
            this.mob.getNavigation().stop();
            return true;
        }
    }
}
