package com.drigohhh.megusmporigins.oraculo;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.item.oraculo.CaduceusPiece;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.oraculo.OraculoRegistry;
import com.drigohhh.megusmporigins.util.WeaponSkills;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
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

// Execução (passiva do Oráculo do Indicador): golpes corpo a corpo carregados (Shin.isCharged) com as armas do Caduceus (CaduceusWeapon) em jogadores
// e mobs (menos aliados, ver MediadorAllies) somam stacks, até 5. Cheios, ficam carregados e o próximo golpe com uma arma
// dispara o efeito dela (e os stacks zeram):
// - Escudo: um dash de ~4 blocos para frente que dá 4 de dano, com os encantamentos dele (WeaponSkills), e empurra quem
//   estiver no caminho;
// - Machadinha: Sangramento (BleedingEffect) no alvo por 5s;
// - Rapieira: +2 de dano por 8s, com ela na mão (velocidade de ataque não ajudaria: ela já bate no ritmo da
//   invulnerabilidade do alvo, um golpe a cada meio segundo);
// - Foice: o golpe ignora metade da armadura do alvo (o escudo dele bloqueia normalmente) e tira no máximo 7 corações de um
//   jogador, para um crítico com Força não matar de uma vez.
// Um golpe sem carga não soma stack nem gasta a Execução: clicar sem parar não adianta.
// Cada golpe conta uma vez (os outros alvos da varredura não somam). Trocar de arma mantém os stacks; 10s sem acertar e
// eles zeram. Os stacks ficam no valor base de um atributo
// sincronizado: o cliente desenha os pontinhos embaixo da mira com eles (CaduceusClient).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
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
    private static final double RAPIER_DAMAGE = 2.0;
    private static final ResourceLocation RAPIER_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "execution_rapier");

    // Foice: quanto da armadura do alvo ainda vale e o máximo de dano num jogador, em pontos de vida
    private static final float SCYTHE_ARMOR_LEFT = 0.5f;
    private static final float SCYTHE_MAX_PLAYER_DAMAGE = 14.0f;

    // Só no servidor: os dashes em andamento e o fim do bônus da Rapieira
    private static final class Dash {
        final Vec3 direction;
        final ItemStack shield;
        int ticksLeft = DASH_TICKS;
        final Set<UUID> hit = new HashSet<>();

        Dash(Vec3 direction, ItemStack shield) {
            this.direction = direction;
            this.shield = shield;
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

    // Um golpe corpo a corpo carregado do Oráculo, com uma arma do Caduceus na mão, num jogador ou mob que não é aliado: a
    // arma, ou null se o golpe não conta
    private static CaduceusWeapon countingWeapon(DamageSource source, LivingEntity victim) {
        Entity attacker = source.getEntity();
        if (dashing || !(attacker instanceof ServerPlayer player) || source.getDirectEntity() != player
                || !Shin.isOraculo(player) || victim == player || !(victim instanceof Mob || victim instanceof Player)
                || !Shin.isCharged(player) || MediadorAllies.isAlly(player, victim)) {
            return null;
        }
        return CaduceusPiece.weaponOf(player.getMainHandItem());
    }

    // Este golpe é a Execução da Foice (os stacks só zeram depois, se ele acertar)
    private static boolean isScytheExecution(DamageSource source, LivingEntity victim) {
        return countingWeapon(source, victim) == CaduceusWeapon.SCYTHE && isCharged((Player) source.getEntity());
    }

    // Foice: a armadura do alvo só segura metade do que seguraria
    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (isScytheExecution(event.getSource(), event.getEntity())) {
            event.addReductionModifier(DamageContainer.Reduction.ARMOR, (container, reduction) -> reduction * SCYTHE_ARMOR_LEFT);
        }
    }

    // Foice: o limite num jogador, contando os corações dourados. LOWEST: depois dos outros mods
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamagePre(LivingDamageEvent.Pre event) {
        if (event.getEntity() instanceof Player victim && event.getNewDamage() > SCYTHE_MAX_PLAYER_DAMAGE
                && isScytheExecution(event.getSource(), victim)) {
            event.setNewDamage(SCYTHE_MAX_PLAYER_DAMAGE);
        }
    }

    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        LivingEntity victim = event.getEntity();
        // Segurado pelos corações dourados também acertou (senão a Execução carregada se repetiria de graça até furá-los)
        if (Shin.landed(event) <= 0) {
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
                // O dano a mais é posto e tirado em rapierTick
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
        DASHES.put(player.getUUID(), new Dash(direction.normalize(), player.getMainHandItem().copy()));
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
            boolean hurt;
            try {
                hurt = target.hurt(player.damageSources().playerAttack(player),
                        WeaponSkills.damage(player, dash.shield, target, DASH_DAMAGE));
            } finally {
                dashing = false;
            }
            target.knockback(DASH_KNOCKBACK, -dash.direction.x, -dash.direction.z);
            if (hurt) {
                WeaponSkills.afterHit(player, dash.shield, target, dash.direction);
            }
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
        rapierTick(player, now);
        if (stacks(player) > 0 && (!Shin.isOraculo(player)
                || now - player.getData(OraculoRegistry.EXECUTION_LAST_HIT) >= RESET_TICKS)) {
            setStacks(player, 0);
        }
    }

    // O bônus da Rapieira vale pelos 8s, e só enquanto ela está na mão (não vai para outra arma)
    private static void rapierTick(ServerPlayer player, long now) {
        Long end = RAPIER_END.get(player.getUUID());
        if (end != null && now >= end) {
            RAPIER_END.remove(player.getUUID());
            end = null;
        }
        AttributeInstance damage = player.getAttribute(Attributes.ATTACK_DAMAGE);
        if (damage == null) {
            return;
        }
        boolean wanted = end != null && Shin.isOraculo(player)
                && CaduceusPiece.weaponOf(player.getMainHandItem()) == CaduceusWeapon.RAPIER;
        if (wanted != damage.hasModifier(RAPIER_ID)) {
            if (wanted) {
                damage.addTransientModifier(new AttributeModifier(RAPIER_ID, RAPIER_DAMAGE,
                        AttributeModifier.Operation.ADD_VALUE));
            } else {
                damage.removeModifier(RAPIER_ID);
            }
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
