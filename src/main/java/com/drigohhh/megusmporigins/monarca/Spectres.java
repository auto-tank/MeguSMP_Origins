package com.drigohhh.megusmporigins.monarca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.compat.SummonerCompat;
import com.drigohhh.megusmporigins.item.monarca.SpectralOrbItem;
import com.drigohhh.megusmporigins.maskeman.Lasso;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.skyborn.Stun;
import com.drigohhh.megusmporigins.util.PrivateGlowTracker;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobSplitEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Espectros da Utopia Assombrada: o mob do orbe volta com a IA original de luta dele (o esqueleto atira, a aranha
// pula...), mas quem escolhe o alvo é o supervisor daqui (supervise), conforme a ordem do dono. Nunca ataca o dono, os
// jogadores do time dele (FTB Teams) nem o que é deles (espectros, bichos domesticados, invocações: MediadorAllies);
// o que um espectro invoca (vexes, os mortos do Necromante do Iron's Spells...) vira espectro também.
// Espectros são temporários: não deixam drops nem XP, não se dividem, não se convertem e somem com o tempo,
// se o dono morrer, sair do servidor ou trocar de dimensão.
// Contorno: o dono vê os espectros dele brilhando de qualquer distância; os outros jogadores só a até 15 blocos
// (util/PrivateGlowTracker, o mesmo contorno privado do Six Eyes e da Ecolocalização Sísmica).
// As ordens do Comando das Bestas (BeastOrders, a skill 3) mudam a escolha: protegendo um aliado, ele toma o lugar do
// dono como quem os espectros seguem e defendem (a âncora); nas posturas de ataque, atacam os mobs, os jogadores ou
// todos ao redor da âncora.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Spectres {
    // Quantas bestas cabem em campo ao mesmo tempo, e no Evoluído
    private static final int MAX_ACTIVE = 4;
    private static final int EVOLVED_MAX_ACTIVE = 6;
    private static final int LIFETIME_TICKS = 60 * 20;
    // Até onde os outros jogadores (fora o dono) veem o contorno de um espectro
    private static final double GLOW_RANGE = 15.0;
    private static final PrivateGlowTracker GLOW = new PrivateGlowTracker("megusmp_origins_spectre", ChatFormatting.WHITE);
    private static boolean glowShown;

    // Marca salva no mob: se o mundo salvar um espectro, ele é descartado ao carregar
    private static final String KEY_OWNER = "megusmp_origins_spectre_owner";

    // Até onde (da âncora) as posturas de ataque procuram alvos
    private static final double AREA_RANGE = 20.0;
    // Até onde (da âncora) uma luta vale; o alvo mandado pelo "Atacar" tem um limite maior
    private static final double LEASH_RANGE = 40.0;
    static final double ORDER_RANGE = 64.0;
    // Golpes (na âncora, dela ou no espectro) mais velhos que isso não chamam mais ninguém para a luta
    private static final int HIT_MEMORY_TICKS = 100;
    // De quanto em quanto tempo o supervisor pensa (escolher alvo, seguir, destravar)
    private static final int THINK_INTERVAL = 10;
    // Lutando sem sair do lugar nem acertar ninguém: reinicia a IA de ataque e, se não adiantar, larga o alvo
    private static final int FIGHT_RESET_TICKS = 100;
    private static final int FIGHT_STUCK_TICKS = 200;
    // Andando, mas há tempo demais sem acertar ninguém (alvo voando, em cima de uma torre...): larga o alvo
    private static final int FIGHT_NO_HIT_TICKS = 400;
    // Longe da âncora sem conseguir andar: teleporta
    private static final int FOLLOW_STUCK_TICKS = 60;
    private static final double FOLLOW_START = 10.0;
    private static final double FOLLOW_TELEPORT = 24.0;
    // Por quanto tempo um alvo largado é ignorado
    private static final int IGNORE_UNREACHABLE_TICKS = 200;
    private static final int IGNORE_REFUSED_TICKS = 20;
    // Sem IA (NoAI) por mais tempo que isso, sem ser um atordoamento do mod: alguém esqueceu de religar
    private static final int NO_AI_LIMIT_TICKS = 200;
    private static final double MIN_FOLLOW_RANGE = 32.0;

    // De onde veio o alvo, da maior prioridade para a menor: um motivo mais forte interrompe um mais fraco
    private enum Reason { ORDER, ANCHOR_ATTACKER, ANCHOR_VICTIM, OWN_ATTACKER, AREA }

    private record Choice(LivingEntity target, Reason reason) {}

    private static final class Spectre {
        private final Mob mob;
        private final ServerPlayer owner;
        @Nullable private final UUID beastId;
        private final long expiresAt;

        // O alvo escolhido pelo supervisor. O do mob (Mob.getTarget) pode ser apagado pela IA dele; este não
        @Nullable private LivingEntity target;
        private Reason reason = Reason.AREA;
        // Golpes até esse gameTime não contam (os de antes da invocação ou de uma ordem de voltar)
        private long ignoreHitsUntil;
        private long lastHit;
        private long lastAdvance;
        private Vec3 lastPosition;
        private boolean resetTried;
        private long noAiSince = -1;
        // Alvos largados (inalcançáveis ou protegidos por alguma skill) e até quando ignorá-los
        private final Map<UUID, Long> ignored = new HashMap<>();

        Spectre(Mob mob, ServerPlayer owner, @Nullable UUID beastId, long now) {
            this.mob = mob;
            this.owner = owner;
            this.beastId = beastId;
            this.expiresAt = now + LIFETIME_TICKS;
            this.ignoreHitsUntil = now;
            this.lastHit = now;
            this.lastAdvance = now;
            this.lastPosition = mob.position();
        }

        Mob mob() {
            return mob;
        }

        ServerPlayer owner() {
            return owner;
        }

        @Nullable
        UUID beastId() {
            return beastId;
        }

        long expiresAt() {
            return expiresAt;
        }
    }

    // Espectros vivos, pelo UUID do mob (só no servidor)
    private static final Map<UUID, Spectre> ACTIVE = new HashMap<>();
    // Invocações de espectros que viram espectro no próximo tick (ver onChangeTarget)
    private static final Set<Mob> PENDING_SUMMONS = new HashSet<>();

    private Spectres() {}

    // Convoca a besta do orbe à frente do dono. Devolve se ela entrou em campo.
    public static boolean summon(ServerPlayer owner, ItemStack orb) {
        return summon(owner, orb, 0.0);
    }

    // side: quantos blocos para o lado (da mira do dono) ela aparece, para várias de uma vez não nascerem umas
    // dentro das outras
    private static boolean summon(ServerPlayer owner, ItemStack orb, double side) {
        CompoundTag beast = SpectralOrbItem.beast(orb);
        UUID beastId = SpectralOrbItem.beastId(orb);
        if (beast == null || beastId == null) {
            owner.displayClientMessage(Component.literal("Este orbe está vazio."), true);
            return false;
        }
        if (findBeast(beastId) != null) {
            owner.displayClientMessage(orb.getHoverName().copy().append(" já está lutando ao seu lado."), true);
            return false;
        }
        if (SpectralMist.refuseSummon(owner)) {
            return false;
        }
        if (countBeasts(owner) >= maxActive(owner)) {
            owner.displayClientMessage(Component.literal("Você já tem " + maxActive(owner) + " bestas em campo."), true);
            return false;
        }

        ServerLevel level = owner.serverLevel();
        if (!(EntityType.create(beast, level).orElse(null) instanceof Mob mob)) {
            owner.displayClientMessage(Component.literal("A besta deste orbe não pode mais ser invocada."), true);
            return false;
        }

        Vec3 look = owner.getLookAngle().multiply(1, 0, 1).normalize();
        Vec3 spot = look.scale(1.5).add(new Vec3(-look.z, 0, look.x).scale(side));
        mob.moveTo(owner.getX() + spot.x, owner.getY(), owner.getZ() + spot.z, owner.getYRot(), 0);
        bind(mob, owner, beastId);
        if (!level.addFreshEntity(mob)) {
            ACTIVE.remove(mob.getUUID());
            owner.displayClientMessage(Component.literal("A besta não conseguiu atravessar para este mundo."), true);
            return false;
        }

        level.sendParticles(ParticleTypes.SOUL, mob.getX(), mob.getY() + mob.getBbHeight() / 2, mob.getZ(),
                30, mob.getBbWidth() / 2, mob.getBbHeight() / 2, mob.getBbWidth() / 2, 0.05);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.EVOKER_PREPARE_SUMMON, SoundSource.PLAYERS, 1.0f, 0.8f);
        return true;
    }

    // Toque na skill 2: convoca de novo a última convocação (UtopiaStorage.lastSummon), as que ainda estão na Utopia e
    // fora de campo, lado a lado
    public static void summonLast(ServerPlayer owner) {
        if (SpectralMist.refuseSummon(owner)) {
            return;
        }
        UtopiaStorage storage = UtopiaStorage.of(owner);
        List<UUID> last = storage.lastSummon();
        if (last.isEmpty()) {
            owner.displayClientMessage(Component.literal("Nenhuma convocação salva: segure a tecla para abrir a Utopia.")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        List<ItemStack> orbs = new ArrayList<>();
        for (UUID beastId : last) {
            ItemStack orb = orbIn(storage, UtopiaStorage.capacity(owner), beastId);
            if (orb != null && findBeast(beastId) == null) {
                orbs.add(orb);
            }
        }
        if (orbs.isEmpty()) {
            owner.displayClientMessage(Component.literal("As bestas da última convocação já estão em campo ou não estão mais na Utopia.")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        int room = maxActive(owner) - countBeasts(owner);
        if (room <= 0) {
            owner.displayClientMessage(Component.literal("Você já tem " + maxActive(owner) + " bestas em campo."), true);
            return;
        }
        int count = Math.min(room, orbs.size());
        for (int i = 0; i < count; i++) {
            summon(owner, orbs.get(i), (i - (count - 1) / 2.0) * 1.5);
        }
    }

    @Nullable
    private static ItemStack orbIn(UtopiaStorage storage, int capacity, UUID beastId) {
        for (int i = 0; i < capacity; i++) {
            ItemStack orb = storage.getItem(i);
            if (SpectralOrbItem.isOrb(orb) && beastId.equals(SpectralOrbItem.beastId(orb))) {
                return orb;
            }
        }
        return null;
    }

    // O botão do baú da Utopia: todos os espectros do dono voltam de uma vez (as bestas e o que elas invocaram).
    // Devolve quantas bestas voltaram.
    public static int dismissAll(ServerPlayer owner) {
        int beasts = 0;
        Iterator<Spectre> it = ACTIVE.values().iterator();
        while (it.hasNext()) {
            Spectre spectre = it.next();
            if (spectre.owner() == owner) {
                if (spectre.beastId() != null && spectre.mob().isAlive()) {
                    beasts++;
                }
                vanish(spectre.mob());
                it.remove();
            }
        }
        return beasts;
    }

    // Os espectros vivos do dono (as bestas e o que elas invocaram), para as ordens (BeastOrders)
    static List<Mob> spectresOf(ServerPlayer owner) {
        List<Mob> mobs = new ArrayList<>();
        for (Spectre spectre : ACTIVE.values()) {
            if (spectre.owner() == owner && spectre.mob().isAlive() && !spectre.mob().isRemoved()) {
                mobs.add(spectre.mob());
            }
        }
        return mobs;
    }

    // O "Atacar" das ordens: vale por cima da postura, com as mesmas regras de quem nunca é atacado. Devolve se o
    // espectro foi para cima do alvo.
    static boolean orderAttack(Mob mob, LivingEntity target) {
        Spectre spectre = ACTIVE.get(mob.getUUID());
        if (spectre == null || !canFight(spectre, target)) {
            return false;
        }
        spectre.ignored.remove(target.getUUID());
        return engage(spectre, target, Reason.ORDER, mob.level().getGameTime());
    }

    // Os espectros do dono largam a luta e esquecem os golpes de antes (ordens de voltar e troca de postura)
    static void calmDown(ServerPlayer owner) {
        for (Spectre spectre : ACTIVE.values()) {
            if (spectre.owner() == owner) {
                spectre.ignoreHitsUntil = spectre.mob().level().getGameTime();
                spectre.ignored.clear();
                disengage(spectre, spectre.ignoreHitsUntil);
                spectre.mob().getNavigation().stop();
            }
        }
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
        // O brilho vanilla seria visto por todos de qualquer distância: o contorno é o privado (ver updateGlow). Também
        // apaga o brilho que um orbe antigo tenha salvo no mob.
        mob.setGlowingTag(false);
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

        // A escolha de alvo passa a ser do supervisor; os goals de ataque e movimento do mob continuam os originais
        mob.targetSelector.removeAllGoals(goal -> true);
        mob.goalSelector.addGoal(0, new FollowOwnerGoal(mob, owner));
        // Mobs presos a um lugar (estruturas, spawners de mods) não atacariam nada fora dele
        mob.clearRestriction();
        // A maioria só acha caminho até 16 blocos: com 32, alcançam os alvos que o dono manda atacar
        AttributeInstance followRange = mob.getAttribute(Attributes.FOLLOW_RANGE);
        if (followRange != null && followRange.getBaseValue() < MIN_FOLLOW_RANGE) {
            followRange.setBaseValue(MIN_FOLLOW_RANGE);
            mob.getNavigation().setMaxVisitedNodesMultiplier(2.0f);
        }
        mob.setTarget(null);

        ACTIVE.put(mob.getUUID(), new Spectre(mob, owner, beastId, owner.level().getGameTime()));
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

    private static int maxActive(ServerPlayer owner) {
        return MistBar.isEvolved(owner) ? EVOLVED_MAX_ACTIVE : MAX_ACTIVE;
    }

    static int countBeasts(ServerPlayer owner) {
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

    // Um espectro e o lado do dono dele (o dono, o time do FTB Teams e o que é deles: espectros, bichos domesticados,
    // invocações) nunca se machucam. Pelo menos um dos dois precisa ser espectro: o resto do dano continua normal.
    private static boolean areAllies(Entity a, @Nullable Entity b) {
        if (b == null || a.level().isClientSide) {
            return false;
        }
        ServerPlayer ownerA = ownerOf(a);
        if (ownerA != null) {
            return MediadorAllies.isAlly(ownerA, b);
        }
        ServerPlayer ownerB = ownerOf(b);
        return ownerB != null && MediadorAllies.isAlly(ownerB, a);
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

            supervise(spectre);
            if (mob.tickCount % 4 == 0) {
                ((ServerLevel) mob.level()).sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                        mob.getX(), mob.getY() + mob.getBbHeight() * 0.5, mob.getZ(),
                        1, mob.getBbWidth() / 3, mob.getBbHeight() / 3, mob.getBbWidth() / 3, 0.01);
            }
        }
        updateGlow(event.getServer());
    }

    // Quem cada jogador vê brilhando: os próprios espectros sempre, os dos outros só a até GLOW_RANGE blocos.
    // Sem nenhum espectro, só roda mais uma vez, para apagar os contornos que sobraram
    private static void updateGlow(MinecraftServer server) {
        if (ACTIVE.isEmpty() && !glowShown) {
            return;
        }
        glowShown = !ACTIVE.isEmpty();
        double rangeSqr = GLOW_RANGE * GLOW_RANGE;
        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            List<Mob> seen = new ArrayList<>();
            for (Spectre spectre : ACTIVE.values()) {
                Mob mob = spectre.mob();
                if (mob.level() == viewer.level()
                        && (spectre.owner() == viewer || mob.distanceToSqr(viewer) <= rangeSqr)) {
                    seen.add(mob);
                }
            }
            GLOW.show(viewer, seen);
            GLOW.tick(viewer, viewer.level().getGameTime());
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        GLOW.forget(event.getEntity().getUUID());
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
            return;
        }
        // Acertou: a luta está andando (ver checkFight)
        Entity attacker = event.getSource().getEntity();
        Spectre spectre = attacker == null ? null : ACTIVE.get(attacker.getUUID());
        if (spectre != null && event.getEntity() == spectre.target) {
            spectre.lastHit = attacker.level().getGameTime();
            spectre.lastAdvance = spectre.lastHit;
            spectre.resetTried = false;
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
        // O próprio mob, outra skill ou outro mod escolhendo por ele: só passa o que a postura aceita, e nunca por cima do
        // alvo mandado pelo "Atacar". Esquecer o alvo (null) passa: o supervisor devolve se ele ainda valer.
        Spectre spectre = ACTIVE.get(entity.getUUID());
        if (spectre == null || target == null || target == spectre.target) {
            return;
        }
        boolean ordered = spectre.target != null && spectre.reason == Reason.ORDER;
        if (ordered || !canFight(spectre, target) || !fitsStance(spectre, target)) {
            event.setCanceled(true);
        }
    }

    // Do lado do dono: ele, os jogadores do time dele e o que é deles
    private static boolean isOnSide(ServerPlayer owner, Entity entity) {
        return MediadorAllies.isAlly(owner, entity);
    }

    // Quem um espectro mata conta como morto pelo dono, como o vanilla faz com o lobo domesticado: sem um jogador na
    // conta, o mob não dá XP nem os itens que só caem para jogadores (vara de blaze, olho de aranha, itens raros...).
    // Vale também se ele morrer de outra coisa (fogo, queda) logo depois do golpe do espectro: o vanilla esquece quem
    // bateu depois de 5s. LOWEST: só a morte que ninguém impediu.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onKill(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || victim instanceof Player || isSpectre(victim)) {
            return;
        }
        Entity killer = event.getSource().getEntity();
        ServerPlayer owner = ownerOf(killer != null ? killer : victim.getLastHurtByMob());
        if (owner != null) {
            victim.setLastHurtByPlayer(owner);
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

    // ===== O supervisor =====
    // Roda no tick do servidor, só para os espectros (ACTIVE), por fora da IA do mob: nenhum outro mob passa por aqui.
    // Existe porque a IA do vanilla apaga o alvo sozinha e não o procura de novo: a aranha no claro e o enderman de dia
    // desistem ao acaso, mobs neutros se acalmam depois de uns segundos, e um alvo inalcançável deixa o mob parado para
    // sempre, "lutando", sem seguir o dono. O alvo do supervisor sobrevive a isso, e tudo que trava tem um limite.

    private static void supervise(Spectre spectre) {
        Mob mob = spectre.mob();
        long now = mob.level().getGameTime();
        if (isHeld(spectre, now)) {
            // Atordoado ou laçado: não luta nem anda, e esse tempo não conta como travado
            spectre.lastHit = now;
            spectre.lastAdvance = now;
            return;
        }
        keepTarget(spectre, now);
        // Pelo relógio do mundo: o do mob congela quando o chunk dele não roda IA, e é aí que ele precisa ser trazido de volta
        if ((now + mob.getId()) % THINK_INTERVAL == 0) {
            think(spectre, now);
        }
    }

    // Sem IA por uma skill (Stun, Lasso). Um NoAI que ninguém tirou depois de NO_AI_LIMIT_TICKS é desfeito.
    private static boolean isHeld(Spectre spectre, long now) {
        Mob mob = spectre.mob();
        if (!mob.isNoAi()) {
            spectre.noAiSince = -1;
            return Lasso.isLassoed(mob);
        }
        if (Stun.isStunned(mob) || spectre.noAiSince < 0) {
            spectre.noAiSince = now;
        } else if (now - spectre.noAiSince >= NO_AI_LIMIT_TICKS) {
            mob.setNoAi(false);
            spectre.noAiSince = -1;
        }
        return true;
    }

    // Todo tick: o alvo do mob é o do supervisor, mesmo que a IA dele o tenha esquecido
    private static void keepTarget(Spectre spectre, long now) {
        Mob mob = spectre.mob();
        LivingEntity current = mob.getTarget();
        if (spectre.target != null && !isValid(mob, spectre.target)) {
            disengage(spectre, now);
            current = null;
        }
        if (current == spectre.target) {
            return;
        }
        if (current != null) {
            // Outra skill o fez mirar em alguém (onChangeTarget já conferiu): passa a ser o alvo dele
            if (isValid(mob, current) && canFight(spectre, current) && fitsStance(spectre, current)) {
                begin(spectre, current, Reason.AREA, now);
            } else {
                mob.setTarget(spectre.target);
            }
        } else {
            mob.setTarget(spectre.target);
            if (mob.getTarget() != spectre.target) {
                // Alguma skill o esconde dos mobs (invisível, submerso...): larga e tenta de novo daqui a pouco
                giveUp(spectre, now, IGNORE_REFUSED_TICKS);
            }
        }
    }

    private static void think(Spectre spectre, long now) {
        Mob mob = spectre.mob();
        LivingEntity anchor = BeastOrders.anchor(spectre.owner());
        spectre.ignored.values().removeIf(until -> until <= now);

        // Escolhas de alvo que outros mods tenham acrescentado depois da invocação
        if (!mob.targetSelector.getAvailableGoals().isEmpty()) {
            mob.targetSelector.removeAllGoals(goal -> true);
        }
        // Barcos e carrinhos prendem os mobs que encostam neles
        if (mob.getVehicle() instanceof VehicleEntity) {
            mob.stopRiding();
        }

        if (mob.position().distanceToSqr(spectre.lastPosition) >= 1.0) {
            spectre.lastPosition = mob.position();
            spectre.lastAdvance = now;
        }

        if (spectre.target != null) {
            checkFight(spectre, anchor, now);
        }
        Choice choice = choose(spectre, anchor, now);
        if (choice != null) {
            engage(spectre, choice.target(), choice.reason(), now);
        }
        if (spectre.target == null) {
            checkFollow(spectre, anchor, now);
        } else if (mob instanceof NeutralMob neutral) {
            // A raiva dos neutros acaba sozinha e leva o alvo junto (e a abelha só ataca com raiva)
            neutral.setPersistentAngerTarget(spectre.target.getUUID());
            if (neutral.getRemainingPersistentAngerTime() < 200) {
                neutral.setRemainingPersistentAngerTime(400);
            }
        }
    }

    // A luta ainda anda? Senão, reinicia a IA de ataque; se nem assim, larga o alvo e volta a seguir (ou acha outro)
    private static void checkFight(Spectre spectre, LivingEntity anchor, long now) {
        double range = spectre.reason == Reason.ORDER ? ORDER_RANGE : LEASH_RANGE;
        if (areAllies(spectre.mob(), spectre.target) || anchor.distanceToSqr(spectre.target) > range * range) {
            disengage(spectre, now);
            return;
        }
        // Ele é que foi parar longe (o enderman se teleporta ao acaso de dia): volta, sem largar o alvo
        if (anchor.distanceToSqr(spectre.mob()) > range * range && teleportNear(spectre.mob(), anchor)) {
            restartGoals(spectre.mob());
        }
        long still = now - spectre.lastAdvance;
        if (still >= FIGHT_STUCK_TICKS || now - spectre.lastHit >= FIGHT_NO_HIT_TICKS) {
            giveUp(spectre, now, IGNORE_UNREACHABLE_TICKS);
        } else if (still >= FIGHT_RESET_TICKS && !spectre.resetTried) {
            spectre.resetTried = true;
            restartGoals(spectre.mob());
        }
    }

    // Sem alvo: longe demais, ou longe e sem conseguir andar, teleporta para perto da âncora
    private static void checkFollow(Spectre spectre, LivingEntity anchor, long now) {
        Mob mob = spectre.mob();
        double distance = mob.distanceToSqr(anchor);
        if (distance < FOLLOW_START * FOLLOW_START || anchor.isSpectator() || mob.isPassenger() || mob.mayBeLeashed()) {
            spectre.lastAdvance = now;
            return;
        }
        boolean stuck = now - spectre.lastAdvance >= FOLLOW_STUCK_TICKS;
        if ((stuck || distance >= FOLLOW_TELEPORT * FOLLOW_TELEPORT) && teleportNear(mob, anchor)) {
            restartGoals(mob);
            spectre.lastPosition = mob.position();
            spectre.lastAdvance = now;
        }
    }

    // Para os goals que estão rodando, sem tirar nenhum: os que ainda valem recomeçam do zero no próximo tick do mob
    private static void restartGoals(Mob mob) {
        mob.getNavigation().stop();
        for (WrappedGoal goal : List.copyOf(mob.goalSelector.getAvailableGoals())) {
            goal.stop();
        }
    }

    // Um alvo por um motivo mais forte que o do atual, ou null para continuar como está
    @Nullable
    private static Choice choose(Spectre spectre, LivingEntity anchor, long now) {
        Mob mob = spectre.mob();
        LivingEntity ordered = BeastOrders.orderedTarget(spectre.owner());
        if (beats(spectre, Reason.ORDER) && ordered != null && isCandidate(spectre, ordered)) {
            return new Choice(ordered, Reason.ORDER);
        }
        LivingEntity attacker = anchor.getLastHurtByMob();
        if (beats(spectre, Reason.ANCHOR_ATTACKER)
                && isRecentHit(spectre, anchor, anchor.getLastHurtByMobTimestamp(), now)
                && isFightNear(spectre, anchor, attacker)) {
            return new Choice(attacker, Reason.ANCHOR_ATTACKER);
        }
        LivingEntity victim = anchor.getLastHurtMob();
        // Bateu de novo em quem o espectro tinha largado: vale outra tentativa
        if (victim != null && anchor.tickCount - anchor.getLastHurtMobTimestamp() <= THINK_INTERVAL) {
            spectre.ignored.remove(victim.getUUID());
        }
        if (beats(spectre, Reason.ANCHOR_VICTIM)
                && isRecentHit(spectre, anchor, anchor.getLastHurtMobTimestamp(), now)
                && isFightNear(spectre, anchor, victim)) {
            return new Choice(victim, Reason.ANCHOR_VICTIM);
        }
        LivingEntity ownAttacker = mob.getLastHurtByMob();
        if (beats(spectre, Reason.OWN_ATTACKER)
                && isRecentHit(spectre, mob, mob.getLastHurtByMobTimestamp(), now)
                && isFightNear(spectre, anchor, ownAttacker)) {
            return new Choice(ownAttacker, Reason.OWN_ATTACKER);
        }
        if (beats(spectre, Reason.AREA) && BeastOrders.stance(spectre.owner()) != BeastOrders.Stance.PROTECT) {
            LivingEntity nearest = nearestAround(spectre, anchor);
            return nearest == null ? null : new Choice(nearest, Reason.AREA);
        }
        return null;
    }

    private static boolean beats(Spectre spectre, Reason reason) {
        return spectre.target == null || reason.compareTo(spectre.reason) < 0;
    }

    // hitTick: o tickCount de "who" na hora do golpe, como o vanilla guarda
    private static boolean isRecentHit(Spectre spectre, LivingEntity who, int hitTick, long now) {
        int age = who.tickCount - hitTick;
        return age >= 0 && age <= HIT_MEMORY_TICKS && now - age > spectre.ignoreHitsUntil;
    }

    private static boolean isFightNear(Spectre spectre, LivingEntity anchor, @Nullable LivingEntity target) {
        return target != null && anchor.distanceToSqr(target) <= LEASH_RANGE * LEASH_RANGE
                && isCandidate(spectre, target) && fitsStance(spectre, target);
    }

    // As posturas de ataque: o mais perto do espectro entre os que estão ao redor da âncora, à vista dela ou dele
    // (senão atacariam os mobs das cavernas embaixo do dono)
    @Nullable
    private static LivingEntity nearestAround(Spectre spectre, LivingEntity anchor) {
        Mob mob = spectre.mob();
        List<LivingEntity> around = mob.level().getEntitiesOfClass(LivingEntity.class,
                anchor.getBoundingBox().inflate(AREA_RANGE), target -> {
                    double range = AREA_RANGE * (target.isInvisible() ? target.getVisibilityPercent(mob) : 1.0);
                    return anchor.distanceToSqr(target) <= range * range
                            && fitsStance(spectre, target) && isCandidate(spectre, target);
                });
        around.sort(Comparator.comparingDouble(mob::distanceToSqr));
        for (LivingEntity target : around) {
            if (mob.getSensing().hasLineOfSight(target) || anchor.hasLineOfSight(target)) {
                return target;
            }
        }
        return null;
    }

    private static boolean isCandidate(Spectre spectre, LivingEntity target) {
        return !spectre.ignored.containsKey(target.getUUID()) && canFight(spectre, target);
    }

    // Ainda dá para lutar com ele (Mob.canAttack recusa mortos, criativo, espectador e jogadores no pacífico)
    private static boolean isValid(Mob mob, LivingEntity target) {
        return target.isAlive() && !target.isRemoved() && target.level() == mob.level() && mob.canAttack(target);
    }

    // Quem um espectro pode atacar, seja qual for a ordem: ninguém do lado do dono, e jogadores só com PvP
    private static boolean canFight(Spectre spectre, LivingEntity target) {
        Mob mob = spectre.mob();
        if (target == mob || target instanceof ArmorStand || target.isInvulnerable() || !isValid(mob, target)
                || mob.isAlliedTo(target) || areAllies(mob, target)) {
            return false;
        }
        return !(target instanceof Player player) || spectre.owner().canHarmPlayer(player);
    }

    // Quem a postura aceita (o alvo mandado pelo "Atacar" não passa por aqui)
    private static boolean fitsStance(Spectre spectre, LivingEntity target) {
        BeastOrders.Stance stance = BeastOrders.stance(spectre.owner());
        if (target instanceof Player) {
            return stance != BeastOrders.Stance.MOBS;
        }
        return switch (stance) {
            case PROTECT -> true;
            case PLAYERS -> false;
            case MOBS -> isAggressive(spectre, target, false);
            case ALL -> isAggressive(spectre, target, true);
        };
    }

    // Mobs agressivos: os hostis e qualquer outro que esteja atacando o lado do dono. Os neutros (enderman, piglin
    // zumbi, lobo...) só nesse segundo caso, para não arrumar briga à toa. ownedToo: os hostis que são de outros
    // jogadores (espectros, invocações) também contam sem precisar atacar antes.
    private static boolean isAggressive(Spectre spectre, LivingEntity target, boolean ownedToo) {
        boolean hostile = target instanceof Enemy || target.getType().getCategory() == MobCategory.MONSTER;
        if (hostile && !(target instanceof NeutralMob) && (ownedToo || !MediadorAllies.isOwnedByPlayer(target))) {
            return true;
        }
        if (BeastOrders.anchor(spectre.owner()).getLastHurtByMob() == target || spectre.mob().getLastHurtByMob() == target) {
            return true;
        }
        return target instanceof Mob mob && mob.getTarget() != null
                && MediadorAllies.isAlly(spectre.owner(), mob.getTarget());
    }

    private static void begin(Spectre spectre, LivingEntity target, Reason reason, long now) {
        if (spectre.target != target) {
            spectre.lastHit = now;
            spectre.lastAdvance = now;
            spectre.resetTried = false;
        }
        spectre.target = target;
        spectre.reason = reason;
    }

    // Devolve se o mob aceitou o alvo (alguma skill pode escondê-lo dos mobs)
    private static boolean engage(Spectre spectre, LivingEntity target, Reason reason, long now) {
        begin(spectre, target, reason, now);
        spectre.mob().setTarget(target);
        if (spectre.mob().getTarget() != target) {
            giveUp(spectre, now, IGNORE_REFUSED_TICKS);
            return false;
        }
        return true;
    }

    private static void disengage(Spectre spectre, long now) {
        spectre.target = null;
        spectre.mob().setTarget(null);
        spectre.lastAdvance = now;
    }

    private static void giveUp(Spectre spectre, long now, int ignoreTicks) {
        if (spectre.target != null) {
            spectre.ignored.put(spectre.target.getUUID(), now + ignoreTicks);
        }
        disengage(spectre, now);
        restartGoals(spectre.mob());
    }

    // Segue a âncora (FollowOwnerGoal do lobo: começa a 10 blocos, para a 2). O teleporte fica com o supervisor
    // (checkFollow), que funciona até com o mob num chunk que não roda IA.
    // No lobo, o ataque tem prioridade maior que seguir; aqui os goals de ataque são os do próprio mob e cada mob usa
    // uma prioridade diferente, então o equivalente é: enquanto houver alvo vivo, o espectro luta em vez de seguir.
    private static class FollowOwnerGoal extends Goal {
        private static final float STOP_DISTANCE = 2.0f;
        private static final double SPEED = 1.0;

        private final Mob mob;
        private final ServerPlayer owner;
        private int timeToRecalcPath;
        private float oldWaterCost;

        FollowOwnerGoal(Mob mob, ServerPlayer owner) {
            this.mob = mob;
            this.owner = owner;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        private LivingEntity anchor() {
            return BeastOrders.anchor(this.owner);
        }

        @Override
        public boolean canUse() {
            return !isFighting() && !unableToMove()
                    && this.mob.distanceToSqr(anchor()) >= FOLLOW_START * FOLLOW_START;
        }

        @Override
        public boolean canContinueToUse() {
            return !this.mob.getNavigation().isDone() && !isFighting() && !unableToMove()
                    && this.mob.distanceToSqr(anchor()) > STOP_DISTANCE * STOP_DISTANCE;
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
            LivingEntity anchor = anchor();
            this.mob.getLookControl().setLookAt(anchor, 10.0f, this.mob.getMaxHeadXRot());
            if (--this.timeToRecalcPath <= 0) {
                this.timeToRecalcPath = this.adjustedTickDelay(10);
                if (!this.mob.getNavigation().moveTo(anchor, SPEED) && isFlier(this.mob)) {
                    // Voadores sem navegação (ghast, vex): vão em linha reta
                    this.mob.getMoveControl().setWantedPosition(anchor.getX(), anchor.getY() + anchor.getBbHeight() + 1,
                            anchor.getZ(), SPEED);
                }
            }
        }

        private boolean isFighting() {
            LivingEntity target = this.mob.getTarget();
            return target != null && target.isAlive();
        }

        private boolean unableToMove() {
            LivingEntity anchor = anchor();
            return !anchor.isAlive() || anchor.level() != this.mob.level()
                    || anchor.isSpectator() || this.mob.isPassenger() || this.mob.mayBeLeashed();
        }
    }

    // TamableAnimal.teleportToAroundBlockPos: 10 tentativas num anel de 2 a 3 blocos em volta da âncora (também o
    // "Chamar" das ordens). Devolve se conseguiu.
    static boolean teleportNear(Mob mob, LivingEntity anchor) {
        if (anchor.level() != mob.level()) {
            return false;
        }
        BlockPos center = anchor.blockPosition();
        RandomSource random = mob.getRandom();
        for (int i = 0; i < 10; i++) {
            int dx = random.nextIntBetweenInclusive(-3, 3);
            int dz = random.nextIntBetweenInclusive(-3, 3);
            if (Math.abs(dx) >= 2 || Math.abs(dz) >= 2) {
                int dy = random.nextIntBetweenInclusive(-1, 1);
                if (maybeTeleportTo(mob, anchor, center.offset(dx, dy, dz))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isFlier(Mob mob) {
        return mob instanceof FlyingMob || mob.isNoGravity() || mob.getNavigation() instanceof FlyingPathNavigation;
    }

    // Um lugar em que o mob fica bem: chão firme; para os voadores, qualquer ar; e a água, para os aquáticos e, com a
    // âncora nadando, para todos os que não se ferem nela
    private static boolean isGoodSpot(Mob mob, LivingEntity anchor, BlockPos pos) {
        PathType type = WalkNodeEvaluator.getPathTypeStatic(mob, pos);
        boolean aquatic = mob.getNavigation() instanceof WaterBoundPathNavigation;
        if (type == PathType.WATER) {
            return aquatic || (anchor.isInWater() && !mob.isSensitiveToWater());
        }
        if (isFlier(mob)) {
            return type == PathType.OPEN || type == PathType.WALKABLE;
        }
        return type == PathType.WALKABLE && !(mob.level().getBlockState(pos.below()).getBlock() instanceof LeavesBlock);
    }

    private static boolean maybeTeleportTo(Mob mob, LivingEntity anchor, BlockPos pos) {
        Vec3 spot = Vec3.atBottomCenterOf(pos);
        if (!isGoodSpot(mob, anchor, pos)
                || !mob.level().noCollision(mob, mob.getBoundingBox().move(spot.subtract(mob.position())))) {
            return false;
        }
        mob.moveTo(spot.x, spot.y, spot.z, mob.getYRot(), mob.getXRot());
        mob.resetFallDistance();
        mob.getNavigation().stop();
        return true;
    }
}
