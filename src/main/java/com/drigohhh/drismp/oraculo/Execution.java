package com.drigohhh.drismp.oraculo;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.item.oraculo.CaduceusPiece;
import com.drigohhh.drismp.mediador.MediadorAllies;
import com.drigohhh.drismp.registry.oraculo.OraculoRegistry;
import com.drigohhh.drismp.skillclock.SkillClocks;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Execução (passiva do Oráculo do Indicador): golpes corpo a corpo com as armas do Caduceus (CaduceusWeapon) em jogadores
// e mobs (menos aliados, ver MediadorAllies) somam stacks, até 5. Cheios, ficam carregados e o próximo golpe com uma arma
// dispara o efeito dela (e os stacks zeram):
// - Escudo: um dash de ~4 blocos para frente que dá 4 de dano e empurra quem estiver no caminho;
// - Machadinha: Sangramento (BleedingEffect) no alvo por 5s;
// - Rapieira: +30% de velocidade de ataque por 8s;
// - Foice: o golpe ignora a armadura do alvo (o escudo dele bloqueia normalmente).
// Cada golpe conta uma vez (os outros alvos da varredura não somam). Trocar de arma mantém os stacks; 10s sem acertar e
// eles zeram. Os stacks ficam no valor base de um atributo
// sincronizado: o cliente desenha os pontinhos embaixo da mira com eles (CaduceusClient).
@EventBusSubscriber(modid = DriSMP.MODID)
public final class Execution {
    public static final int MAX_STACKS = 5;
    private static final int RESET_TICKS = 10 * 20;

    // Escudo: ~4 blocos em 5 ticks
    private static final int DASH_TICKS = 5;
    private static final double DASH_SPEED = 0.8;
    private static final float DASH_DAMAGE = 4.0f;
    private static final float DASH_KNOCKBACK = 0.8f;
    private static final double DASH_REACH = 0.6;

    // Machadinha
    private static final int BLEED_TICKS = 5 * 20;

    // Rapieira
    private static final int RAPIER_TICKS = 8 * 20;
    private static final double RAPIER_SPEED = 0.3;
    private static final ResourceLocation RAPIER_ID = ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "execution_rapier");

    // Só no servidor: os dashes em andamento e o fim do bônus da Rapieira
    private static final class Dash {
        final Vec3 direction;
        int ticksLeft = DASH_TICKS;
        final Set<UUID> hit = new HashSet<>();

        Dash(Vec3 direction) {
            this.direction = direction;
        }
    }

    private static final Map<UUID, Dash> DASHES = new HashMap<>();
    private static final Map<UUID, Long> RAPIER_END = new HashMap<>();
    // O dano do dash é um golpe do jogador: não pode contar stack nem disparar outra Execução
    private static boolean dashing;

    private Execution() {}

    // ===== Leitura (vale nos dois lados: o atributo é sincronizado) =====

    public static int stacks(Player player) {
        return (int) Math.round(player.getAttributeBaseValue(OraculoRegistry.EXECUTION));
    }

    public static boolean isCharged(Player player) {
        return stacks(player) >= MAX_STACKS;
    }

    // ===== Os golpes =====

    // Um golpe corpo a corpo do Oráculo, com uma arma do Caduceus na mão, num jogador ou mob que não é aliado: a arma, ou
    // null se o golpe não conta
    private static CaduceusWeapon countingWeapon(DamageSource source, LivingEntity victim) {
        Entity attacker = source.getEntity();
        if (dashing || !(attacker instanceof ServerPlayer player) || source.getDirectEntity() != player
                || !Shin.isOraculo(player) || victim == player || !(victim instanceof Mob || victim instanceof Player)
                || MediadorAllies.isAlly(player, victim)) {
            return null;
        }
        return CaduceusPiece.weaponOf(player.getMainHandItem());
    }

    // Foice carregada: a armadura do alvo não conta (antes da conta da armadura; os stacks só zeram se o golpe acertar)
    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (countingWeapon(event.getSource(), event.getEntity()) == CaduceusWeapon.SCYTHE
                && isCharged((Player) event.getSource().getEntity())) {
            event.addReductionModifier(DamageContainer.Reduction.ARMOR, (container, reduction) -> 0.0f);
        }
    }

    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        LivingEntity victim = event.getEntity();
        if (event.getNewDamage() <= 0) {
            return;
        }
        CaduceusWeapon weapon = countingWeapon(event.getSource(), victim);
        if (weapon == null) {
            return;
        }
        ServerPlayer player = (ServerPlayer) event.getSource().getEntity();
        long now = player.level().getGameTime();
        // Um golpe conta uma vez só: os outros alvos da varredura (Foice, Rapieira) chegam no mesmo tick
        if (player.getData(OraculoRegistry.EXECUTION_LAST_HIT) == now) {
            return;
        }
        player.setData(OraculoRegistry.EXECUTION_LAST_HIT, now);
        if (isCharged(player)) {
            setStacks(player, 0);
            execute(player, victim, weapon);
            return;
        }
        setStacks(player, stacks(player) + 1);
        if (isCharged(player)) {
            // Só ele ouve: os stacks estão carregados
            player.playNotifySound(SoundEvents.ARROW_HIT_PLAYER, SoundSource.PLAYERS, 0.6f, 1.6f);
        }
    }

    private static void execute(ServerPlayer player, LivingEntity victim, CaduceusWeapon weapon) {
        ServerLevel level = player.serverLevel();
        double y = victim.getY() + victim.getBbHeight() * 0.6;
        level.sendParticles(ParticleTypes.ENCHANTED_HIT, victim.getX(), y, victim.getZ(), 20, 0.4, 0.4, 0.4, 0.2);
        switch (weapon) {
            case SHIELD -> startDash(player);
            case HATCHET -> {
                victim.addEffect(new MobEffectInstance(OraculoRegistry.BLEEDING, BLEED_TICKS, 0), player);
                level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.PLAYER_ATTACK_CRIT,
                        SoundSource.PLAYERS, 1.0f, 0.7f);
            }
            case RAPIER -> {
                AttributeInstance speed = player.getAttribute(Attributes.ATTACK_SPEED);
                if (speed != null) {
                    speed.removeModifier(RAPIER_ID);
                    speed.addTransientModifier(new AttributeModifier(RAPIER_ID, RAPIER_SPEED,
                            AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
                }
                RAPIER_END.put(player.getUUID(), player.level().getGameTime() + RAPIER_TICKS);
                level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP,
                        SoundSource.PLAYERS, 1.0f, 1.6f);
            }
            case SCYTHE -> level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.ARMOR_EQUIP_CHAIN,
                    SoundSource.PLAYERS, 1.0f, 0.6f);
        }
    }

    // ===== O dash do Escudo =====

    private static void startDash(ServerPlayer player) {
        Vec3 look = player.getLookAngle();
        Vec3 direction = new Vec3(look.x, 0.0, look.z);
        if (direction.lengthSqr() < 1.0E-4) {
            return;
        }
        DASHES.put(player.getUUID(), new Dash(direction.normalize()));
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SHIELD_BLOCK,
                SoundSource.PLAYERS, 1.0f, 0.8f);
    }

    private static void dashTick(ServerPlayer player, Dash dash) {
        Vec3 motion = player.getDeltaMovement();
        player.setDeltaMovement(dash.direction.x * DASH_SPEED, Math.min(motion.y, 0.0), dash.direction.z * DASH_SPEED);
        player.hurtMarked = true;
        ServerLevel level = player.serverLevel();
        level.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.2, player.getZ(), 2, 0.2, 0.1, 0.2, 0.0);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(DASH_REACH),
                target -> target != player && !dash.hit.contains(target.getUUID())
                        && MediadorAllies.isHarmableFoe(player, target))) {
            dash.hit.add(target.getUUID());
            dashing = true;
            try {
                target.hurt(player.damageSources().playerAttack(player), DASH_DAMAGE);
            } finally {
                dashing = false;
            }
            target.knockback(DASH_KNOCKBACK, -dash.direction.x, -dash.direction.z);
        }
        dash.ticksLeft--;
        if (dash.ticksLeft <= 0) {
            DASHES.remove(player.getUUID());
            // Freia no fim, para não sair deslizando
            player.setDeltaMovement(dash.direction.x * 0.2, player.getDeltaMovement().y, dash.direction.z * 0.2);
            player.hurtMarked = true;
        }
    }

    // ===== O tick: dash, Rapieira e stacks que zeram =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        long now = player.level().getGameTime();
        Dash dash = DASHES.get(player.getUUID());
        if (dash != null) {
            if (player.isAlive() && !player.isSpectator()) {
                dashTick(player, dash);
            } else {
                DASHES.remove(player.getUUID());
            }
        }
        Long rapierEnd = RAPIER_END.get(player.getUUID());
        if (rapierEnd != null && now >= rapierEnd) {
            endRapier(player);
        }
        // O relógio do mundo pode ter voltado: o último golpe nunca fica no futuro (senão os stacks não zeravam mais)
        SkillClocks.clampStoredTime(player, OraculoRegistry.EXECUTION_LAST_HIT, 0);
        if (stacks(player) > 0 && (!Shin.isOraculo(player)
                || now - player.getData(OraculoRegistry.EXECUTION_LAST_HIT) >= RESET_TICKS)) {
            setStacks(player, 0);
        }
    }

    private static void endRapier(ServerPlayer player) {
        RAPIER_END.remove(player.getUUID());
        AttributeInstance speed = player.getAttribute(Attributes.ATTACK_SPEED);
        if (speed != null) {
            speed.removeModifier(RAPIER_ID);
        }
    }

    private static void setStacks(ServerPlayer player, int stacks) {
        AttributeInstance instance = player.getAttribute(OraculoRegistry.EXECUTION);
        if (instance != null) {
            instance.setBaseValue(Math.clamp(stacks, 0, MAX_STACKS));
        }
    }

    // ===== Morte e saída =====

    // O valor base do atributo passa para o jogador que renasce: os stacks zeram
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (event.isWasDeath() && event.getEntity() instanceof ServerPlayer player) {
            setStacks(player, 0);
            DASHES.remove(player.getUUID());
            RAPIER_END.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        DASHES.remove(event.getEntity().getUUID());
        RAPIER_END.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        DASHES.clear();
        RAPIER_END.clear();
    }
}
