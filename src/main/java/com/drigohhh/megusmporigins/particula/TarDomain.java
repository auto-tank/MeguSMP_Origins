package com.drigohhh.megusmporigins.particula;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.compat.FtbTeamsCompat;
import com.drigohhh.megusmporigins.monarca.Spectres;
import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import com.drigohhh.megusmporigins.registry.particula.ParticulaRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

// Emissário do Piche, segurando a tecla (TarEmissary): o Domínio de Piche. Gasta a barra inteira (precisa de pelo menos
// 2%) e picha o chão em volta dele por 30s; a recarga de 1 minuto começa no fim.
// - O raio depende do que foi gasto: de 2% a 20% = 2 blocos; 20% = 5; 40% = 6; 60% = 7; 80% = 8; 100% = 10. A área
//   acompanha ele, do Y dele até 2 blocos abaixo e 5 acima. O piche é só visual (TarClient): nenhum bloco muda.
// - Ele: Lentidão I e sem pular (correr pode); encostado numa parede, sobe por ela como numa vinha (TarClient) e não
//   leva dano de queda enquanto está nela.
// - Quem não é do time dele (FTB Teams, ver FtbTeamsCompat) e está na área: lento como na areia das almas, sem pular e
//   com Fraqueza I. A 100%, também afunda um pouco no chão (só no desenho) e fica 50% mais lento.
// - Acima de 50%: todo mob hostil que estiver ou entrar na área vira mob de piche até o fim do Domínio: fica preto,
//   não ataca ele nem o time dele (nem é atacado por eles), cada golpe dele dá Wither I por 10s e, ao morrer, ele estoura:
//   empurrão, 1 coração de dano e Wither por 20s só em quem não é aliado. Chefes (tag megusmp_origins:uncapturable) e espectros
//   do Monarca não viram.
// - A 100%: a arma da mão dele ganha o 2º nível do piche de graça (TarWeapons.coatFree), por mais 1 minuto depois.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class TarDomain {
    public static final int DURATION_TICKS = 30 * 20;
    private static final int COOLDOWN_TICKS = 60 * 20;
    // A altura da área, a partir do Y de quem usou
    public static final int BELOW = 2;
    public static final int ABOVE = 5;
    // Só com pelo menos isso na barra
    private static final double MIN_SPENT = 2.0;
    private static final double MOB_THRESHOLD = 50.0;
    private static final double FULL = 100.0;
    // Areia das almas: 40% da velocidade; a 100%, mais 50% a menos
    private static final double MIRE_SPEED = -0.6;
    private static final double SINK_SPEED = -0.5;
    private static final int WEAKNESS_TICKS = 30;
    private static final int SLOWNESS_TICKS = 10;
    private static final int MOB_WITHER_TICKS = 10 * 20;
    private static final double BURST_RADIUS = 3.0;
    private static final float BURST_DAMAGE = 2.0f;
    private static final int BURST_WITHER_TICKS = 20 * 20;
    private static final int FREE_COAT_INTERVAL = 10;

    private static final ResourceLocation DOMAIN_ID = id("tar_domain");
    private static final ResourceLocation STATE_ID = id("tar_state");
    private static final ResourceLocation MIRE_SPEED_ID = id("tar_mire_speed");
    private static final ResourceLocation SINK_SPEED_ID = id("tar_sink_speed");
    private static final ResourceLocation MIRE_JUMP_ID = id("tar_mire_jump");
    private static final ResourceLocation CASTER_JUMP_ID = id("tar_domain_jump");

    public static final int STATE_MIRED = 1;
    public static final int STATE_SUNK = 2;
    public static final int STATE_TAR_MOB = 3;

    private record Domain(UUID caster, double spent, long endsAt) {}

    // Só no servidor: os Domínios ativos (pelo UUID de quem usou), as criaturas atoladas agora (e como) e os mobs de
    // piche (e de quem)
    private static final Map<UUID, Domain> DOMAINS = new HashMap<>();
    private static Map<LivingEntity, Integer> mired = new HashMap<>();
    private static final Map<Mob, UUID> TAR_MOBS = new HashMap<>();

    private TarDomain() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, path);
    }

    // ===== Vale nos dois lados (atributos sincronizados) =====

    // Quanto da barra o Domínio ativo dele gastou (0 = sem Domínio)
    public static double spent(Player player) {
        return player.getAttributeValue(ParticulaRegistry.TAR_DOMAIN);
    }

    public static int radius(double spent) {
        if (spent >= 100) {
            return 10;
        }
        if (spent >= 80) {
            return 8;
        }
        if (spent >= 60) {
            return 7;
        }
        if (spent >= 40) {
            return 6;
        }
        return spent >= 20 ? 5 : 2;
    }

    public static int state(LivingEntity entity) {
        AttributeInstance instance = entity.getAttribute(ParticulaRegistry.TAR_STATE);
        return instance == null ? 0 : (int) instance.getValue();
    }

    // ===== Ativar e acabar =====

    static void activate(ServerPlayer player) {
        if (DOMAINS.containsKey(player.getUUID())) {
            return;
        }
        long now = player.level().getGameTime();
        long remaining = player.getData(ParticulaRegistry.TAR_DOMAIN_COOLDOWN_END) - now;
        if (remaining > 0) {
            player.displayClientMessage(Component.literal("Domínio de Piche em recarga (" + (remaining + 19) / 20 + "s)"), true);
            return;
        }
        double spent = Math.floor(TarStock.tar(player));
        if (spent < MIN_SPENT) {
            player.displayClientMessage(Component.literal("Piche insuficiente: o Domínio precisa de 2% da barra"), true);
            return;
        }
        TarStock.set(player, TarStock.tar(player) - spent);
        DOMAINS.put(player.getUUID(), new Domain(player.getUUID(), spent, now + DURATION_TICKS));
        setModifier(player, ParticulaRegistry.TAR_DOMAIN, DOMAIN_ID, spent, AttributeModifier.Operation.ADD_VALUE);
        setModifier(player, Attributes.JUMP_STRENGTH, CASTER_JUMP_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        ServerLevel level = player.serverLevel();
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.PLAYERS, 1.5f, 0.6f);
        level.sendParticles(ParticleTypes.SQUID_INK, player.getX(), player.getY() + 0.2, player.getZ(),
                30, radius(spent) / 2.0, 0.1, radius(spent) / 2.0, 0.02);
        player.displayClientMessage(Component.literal("Domínio de Piche: " + (int) spent + "% da barra, "
                + radius(spent) + " blocos").withStyle(ChatFormatting.DARK_GRAY), true);
    }

    // Acabou (tempo, morte ou saída do jogo): ele volta ao normal, a recarga começa e os mobs de piche voltam a ser o que
    // eram. Os atolados se soltam no tick seguinte (não estão mais em Domínio nenhum)
    private static void finish(@Nullable ServerPlayer player, UUID caster) {
        DOMAINS.remove(caster);
        for (Iterator<Map.Entry<Mob, UUID>> it = TAR_MOBS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Mob, UUID> entry = it.next();
            if (entry.getValue().equals(caster)) {
                revert(entry.getKey());
                it.remove();
            }
        }
        if (player == null) {
            return;
        }
        removeModifier(player, ParticulaRegistry.TAR_DOMAIN, DOMAIN_ID);
        removeModifier(player, Attributes.JUMP_STRENGTH, CASTER_JUMP_ID);
        MobEffectInstance slowness = player.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        if (slowness != null && slowness.getAmplifier() == 0 && slowness.getDuration() <= SLOWNESS_TICKS) {
            player.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        }
        player.setData(ParticulaRegistry.TAR_DOMAIN_COOLDOWN_END, player.level().getGameTime() + COOLDOWN_TICKS);
        if (player.isAlive()) {
            player.displayClientMessage(Component.literal("O Domínio de Piche secou").withStyle(ChatFormatting.DARK_GRAY), true);
        }
    }

    // A Repatriação levou ele para a praia dos mortos: o Domínio acaba ali (com a recarga)
    static void interrupt(ServerPlayer player) {
        if (DOMAINS.containsKey(player.getUUID())) {
            finish(player, player.getUUID());
        }
    }

    // ===== A cada tick =====

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (DOMAINS.isEmpty() && mired.isEmpty() && TAR_MOBS.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        Map<LivingEntity, Integer> now = new HashMap<>();
        for (Domain domain : DOMAINS.values().toArray(new Domain[0])) {
            ServerPlayer caster = server.getPlayerList().getPlayer(domain.caster());
            if (caster == null || !caster.isAlive() || caster.level().getGameTime() >= domain.endsAt()) {
                finish(caster, domain.caster());
                continue;
            }
            tickCaster(caster, domain);
            sweep(caster, domain, now);
        }
        // Atola quem está numa área agora e solta quem saiu (ou cujo Domínio acabou)
        now.forEach(TarDomain::mire);
        for (LivingEntity entity : mired.keySet()) {
            if (!now.containsKey(entity)) {
                release(entity);
            }
        }
        mired = now;
        tickTarMobs();
    }

    private static void tickCaster(ServerPlayer caster, Domain domain) {
        MobEffectInstance slowness = caster.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        if (slowness == null || (slowness.getAmplifier() == 0 && slowness.getDuration() < SLOWNESS_TICKS / 2)) {
            caster.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SLOWNESS_TICKS, 0, false, false, true));
        }
        // Subindo ou descendo pela parede (TarClient), a queda não conta
        if (caster.horizontalCollision) {
            caster.resetFallDistance();
        }
        if (domain.spent() >= FULL && caster.tickCount % FREE_COAT_INTERVAL == 0) {
            TarWeapons.coatFree(caster);
        }
    }

    // Quem está na área agora: os inimigos atolam e, acima de 50%, os mobs hostis viram piche
    private static void sweep(ServerPlayer caster, Domain domain, Map<LivingEntity, Integer> now) {
        int radius = radius(domain.spent());
        boolean full = domain.spent() >= FULL;
        boolean turnsMobs = domain.spent() > MOB_THRESHOLD;
        double reach = (radius + 0.5) * (radius + 0.5);
        int y = caster.getBlockY();
        AABB area = new AABB(caster.getX() - radius - 1, y - BELOW, caster.getZ() - radius - 1,
                caster.getX() + radius + 1, y + ABOVE + 1, caster.getZ() + radius + 1);
        for (LivingEntity entity : caster.serverLevel().getEntitiesOfClass(LivingEntity.class, area,
                entity -> entity != caster && entity.isAlive() && !entity.isSpectator())) {
            double dx = entity.getX() - caster.getX();
            double dz = entity.getZ() - caster.getZ();
            if (dx * dx + dz * dz > reach || isFriendly(domain.caster(), entity)
                    || (entity instanceof Player player && player.isCreative())) {
                continue;
            }
            if (turnsMobs && entity instanceof Mob mob && canTurn(mob)) {
                turn(mob, domain.caster());
            } else {
                now.merge(entity, full ? STATE_SUNK : STATE_MIRED, Math::max);
            }
        }
    }

    // ===== Atolados =====

    private static void mire(LivingEntity entity, int state) {
        setModifier(entity, ParticulaRegistry.TAR_STATE, STATE_ID, state, AttributeModifier.Operation.ADD_VALUE);
        setModifier(entity, Attributes.MOVEMENT_SPEED, MIRE_SPEED_ID, MIRE_SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        if (state == STATE_SUNK) {
            setModifier(entity, Attributes.MOVEMENT_SPEED, SINK_SPEED_ID, SINK_SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        } else {
            removeModifier(entity, Attributes.MOVEMENT_SPEED, SINK_SPEED_ID);
        }
        setModifier(entity, Attributes.JUMP_STRENGTH, MIRE_JUMP_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        MobEffectInstance weakness = entity.getEffect(MobEffects.WEAKNESS);
        if (weakness == null || (weakness.getAmplifier() == 0 && weakness.getDuration() < WEAKNESS_TICKS / 2)) {
            entity.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, WEAKNESS_TICKS, 0, false, true, true));
        }
    }

    private static void release(LivingEntity entity) {
        removeModifier(entity, Attributes.MOVEMENT_SPEED, MIRE_SPEED_ID);
        removeModifier(entity, Attributes.MOVEMENT_SPEED, SINK_SPEED_ID);
        removeModifier(entity, Attributes.JUMP_STRENGTH, MIRE_JUMP_ID);
        if (!(entity instanceof Mob mob && TAR_MOBS.containsKey(mob))) {
            removeModifier(entity, ParticulaRegistry.TAR_STATE, STATE_ID);
        }
    }

    // ===== Mobs de piche =====

    private static boolean canTurn(Mob mob) {
        return mob instanceof Enemy
                && !mob.getType().is(MonarcaRegistry.UNCAPTURABLE)
                && !Spectres.isSpectre(mob)
                && !TAR_MOBS.containsKey(mob);
    }

    private static void turn(Mob mob, UUID caster) {
        release(mob);
        TAR_MOBS.put(mob, caster);
        setModifier(mob, ParticulaRegistry.TAR_STATE, STATE_ID, STATE_TAR_MOB, AttributeModifier.Operation.ADD_VALUE);
        LivingEntity target = mob.getTarget();
        if (target != null && isFriendly(caster, target)) {
            mob.setTarget(null);
        }
        ServerLevel level = (ServerLevel) mob.level();
        level.sendParticles(ParticleTypes.SQUID_INK, mob.getX(), mob.getY() + mob.getBbHeight() / 2, mob.getZ(),
                15, mob.getBbWidth() / 2, mob.getBbHeight() / 2, mob.getBbWidth() / 2, 0.02);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.HOSTILE, 1.0f, 0.7f);
    }

    private static void revert(Mob mob) {
        removeModifier(mob, ParticulaRegistry.TAR_STATE, STATE_ID);
    }

    private static void tickTarMobs() {
        for (Iterator<Map.Entry<Mob, UUID>> it = TAR_MOBS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Mob, UUID> entry = it.next();
            Mob mob = entry.getKey();
            if (mob.isRemoved() || !mob.isAlive()) {
                it.remove();
                continue;
            }
            LivingEntity target = mob.getTarget();
            if (target != null && isFriendly(entry.getValue(), target)) {
                mob.setTarget(null);
            }
            if (mob.tickCount % 10 == 0) {
                ((ServerLevel) mob.level()).sendParticles(ParticleTypes.SQUID_INK, mob.getX(), mob.getY() + mob.getBbHeight() * 0.6,
                        mob.getZ(), 1, mob.getBbWidth() / 3, mob.getBbHeight() / 4, mob.getBbWidth() / 3, 0.0);
            }
        }
    }

    // Quem é do lado de quem usou o Domínio: ele, os jogadores do time dele e os mobs de piche dele ou do time
    private static boolean isFriendly(UUID caster, Entity entity) {
        if (entity instanceof Player player) {
            return FtbTeamsCompat.sameTeam(caster, player.getUUID());
        }
        UUID owner = entity instanceof Mob mob ? TAR_MOBS.get(mob) : null;
        return owner != null && FtbTeamsCompat.sameTeam(caster, owner);
    }

    @Nullable
    private static UUID tarOwner(@Nullable Entity entity) {
        return entity instanceof Mob mob && !entity.level().isClientSide ? TAR_MOBS.get(mob) : null;
    }

    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        UUID owner = tarOwner(event.getEntity());
        LivingEntity target = event.getNewAboutToBeSetTarget();
        if (owner != null && target != null && isFriendly(owner, target)) {
            event.setNewAboutToBeSetTarget(null);
        }
    }

    // Mobs de piche e o lado de quem os fez não se machucam
    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        Entity attacker = event.getSource().getEntity();
        UUID attackerOwner = tarOwner(attacker);
        UUID victimOwner = tarOwner(event.getEntity());
        if ((attackerOwner != null && isFriendly(attackerOwner, event.getEntity()))
                || (victimOwner != null && attacker != null && isFriendly(victimOwner, attacker))) {
            event.setCanceled(true);
        }
    }

    // Os golpes de um mob de piche murcham
    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        Entity attacker = event.getSource().getEntity();
        if (event.getNewDamage() > 0 && tarOwner(attacker) != null) {
            event.getEntity().addEffect(new MobEffectInstance(MobEffects.WITHER, MOB_WITHER_TICKS, 0), attacker);
        }
    }

    // O mob de piche estoura ao morrer: só o efeito de uma explosão (nada quebra), com empurrão, 1 coração de dano e
    // Wither por 20s em quem não é aliado
    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide) {
            return;
        }
        UUID owner = TAR_MOBS.remove(mob);
        if (owner == null) {
            return;
        }
        ServerLevel level = (ServerLevel) mob.level();
        double x = mob.getX();
        double y = mob.getY() + mob.getBbHeight() / 2;
        double z = mob.getZ();
        level.sendParticles(ParticleTypes.EXPLOSION, x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
        level.sendParticles(ParticleTypes.SQUID_INK, x, y, z, 40, mob.getBbWidth() / 2, mob.getBbHeight() / 2, mob.getBbWidth() / 2, 0.15);
        level.playSound(null, x, y, z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 0.7f, 1.4f);

        Holder<net.minecraft.world.damagesource.DamageType> type = level.registryAccess()
                .registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(ParticulaRegistry.TAR_BURST);
        ServerPlayer caster = level.getServer().getPlayerList().getPlayer(owner);
        DamageSource source = new DamageSource(type, mob, caster);
        AABB area = mob.getBoundingBox().inflate(BURST_RADIUS);
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, area, entity -> entity != mob && entity.isAlive())) {
            if (isFriendly(owner, entity) || entity.distanceToSqr(x, y, z) > (BURST_RADIUS + 1) * (BURST_RADIUS + 1)) {
                continue;
            }
            entity.hurt(source, BURST_DAMAGE);
            entity.knockback(0.6, x - entity.getX(), z - entity.getZ());
            entity.hurtMarked = true;
            entity.addEffect(new MobEffectInstance(MobEffects.WITHER, BURST_WITHER_TICKS, 0), caster);
        }
    }

    // O relógio acima da fome (o do Emissário do Piche): o Domínio em laranja e depois o minuto de recarga em cinza
    @SubscribeEvent
    public static void onClockTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean particula = TarStock.isParticula(player);
        long domainEnd = 0L;
        long cooldownEnd = 0L;
        if (particula) {
            Domain domain = DOMAINS.get(player.getUUID());
            if (domain != null && domain.endsAt() > player.level().getGameTime()) {
                domainEnd = domain.endsAt();
            }
            // O relógio do mundo pode ter voltado: o fim da recarga nunca passa de 1 minuto à frente
            SkillClocks.clampStoredTime(player, ParticulaRegistry.TAR_DOMAIN_COOLDOWN_END, COOLDOWN_TICKS);
            cooldownEnd = player.getData(ParticulaRegistry.TAR_DOMAIN_COOLDOWN_END);
        }
        SkillClocks.sync(player, SkillClock.TAR_EMISSARY, particula, domainEnd, DURATION_TICKS, 0L, 0, cooldownEnd,
                COOLDOWN_TICKS);
    }

    // ===== Saída e desligamento =====

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && DOMAINS.containsKey(player.getUUID())) {
            finish(player, player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        DOMAINS.clear();
        mired = new HashMap<>();
        TAR_MOBS.clear();
    }

    // ===== Modificadores =====

    private static void setModifier(LivingEntity entity, Holder<Attribute> attribute, ResourceLocation id, double amount,
                                    AttributeModifier.Operation operation) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier current = instance.getModifier(id);
        if (current == null || current.amount() != amount) {
            instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, operation));
        }
    }

    private static void removeModifier(LivingEntity entity, Holder<Attribute> attribute, ResourceLocation id) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance != null && instance.getModifier(id) != null) {
            instance.removeModifier(id);
        }
    }
}
