package com.drigohhh.megusmporigins.superiorum;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.darkslayer.DarkSlayer;
import com.drigohhh.megusmporigins.entity.superiorum.MoonSlashEntity;
import com.drigohhh.megusmporigins.item.superiorum.EnvySwordItem;
import com.drigohhh.megusmporigins.registry.superiorum.SuperiorUmRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import com.drigohhh.megusmporigins.util.WeaponSkills;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// Go no Kata: Ouroboros (tecla 3 do Superior Um; o poder do NeoOrigins só roda /megusmp_origins_ouroboros). De dia ou de
// noite. Um corte horizontal (MoonSlashEntity) que sai dela e corre até RANGE blocos em SWEEP_TICKS, num arco de
// ±HALF_ANGLE graus para a frente, na altura dela (de -0,5 a +3 blocos dos pés), sem atravessar paredes (precisa ver o
// alvo). Cada inimigo que a frente do corte alcança leva BASE_DAMAGE (4 corações) + o bônus de dano da arma na mão (a
// Espada da Inveja: 19 no total), com os encantamentos da arma (WeaponSkills); a Força não conta. O dano respeita a
// armadura. Quem é cortado fica com Wither por 3s (e cego por 1s, se a arma for a Espada da Inveja, como nos golpes dela)
// e é empurrado de leve.
// O som: o corte e o fogo correndo. Recarga: COOLDOWN_TICKS (7s).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Ouroboros {
    public static final int COOLDOWN_TICKS = 7 * 20;
    private static final float BASE_DAMAGE = 8.0f;
    private static final double RANGE = MoonSlashEntity.RANGE;
    private static final int SWEEP_TICKS = MoonSlashEntity.SWEEP_TICKS;
    private static final double HALF_ANGLE_COS = Math.cos(Math.toRadians(MoonSlashEntity.HALF_ANGLE));
    private static final double BELOW = 0.5;
    private static final double ABOVE = 3.0;
    private static final int WITHER_TICKS = 3 * 20;
    private static final double PUSH = 0.4;
    static final String NAME = "Ouroboros";

    // O corte correndo: de onde saiu, a direção (horizontal), o dano, a arma no momento e quem já foi cortado
    private static final class Slash {
        final ServerLevel level;
        final Vec3 origin;
        final Vec3 eye;
        final Vec3 forward;
        final float damage;
        final ItemStack weapon;
        final Set<UUID> hit = new HashSet<>();
        int ticks;

        Slash(ServerLevel level, Vec3 origin, Vec3 eye, Vec3 forward, float damage, ItemStack weapon) {
            this.level = level;
            this.origin = origin;
            this.eye = eye;
            this.forward = forward;
            this.damage = damage;
            this.weapon = weapon;
        }
    }

    // Só no servidor: o corte de cada jogador
    private static final Map<UUID, Slash> SLASHES = new ConcurrentHashMap<>();

    private Ouroboros() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_ouroboros")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void use(ServerPlayer player) {
        if (!SuperiorUm.isSuperiorUm(player) || !SkillClocks.freshPress(player, SkillClock.OUROBOROS)
                || !SuperiorUm.canAct(player)) {
            return;
        }
        if (SkillClocks.refuseIfCooling(player, player.getData(SuperiorUmRegistry.OUROBOROS_USED), COOLDOWN_TICKS, NAME)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        player.setData(SuperiorUmRegistry.OUROBOROS_USED, level.getGameTime());
        float yaw = player.getYRot();
        double radians = Math.toRadians(yaw);
        Vec3 forward = new Vec3(-Math.sin(radians), 0.0, Math.cos(radians));
        Vec3 origin = player.position().add(0.0, player.getBbHeight() * 0.55, 0.0);
        ItemStack weapon = player.getMainHandItem().copy();
        SLASHES.put(player.getUUID(), new Slash(level, origin, player.getEyePosition(), forward,
                BASE_DAMAGE + weaponBonus(weapon), weapon));

        MoonSlashEntity.spawn(level, origin, yaw);
        DarkSlayer.swingYamato(player);
        // O corte e o fogo correndo
        SuperiorUm.sound(level, origin, SoundEvents.PLAYER_ATTACK_SWEEP, 1.4f, 0.6f);
        SuperiorUm.sound(level, origin, SoundEvents.FIRECHARGE_USE, 1.0f, 0.7f);
        SuperiorUm.sound(level, origin, SoundEvents.BLAZE_SHOOT, 0.9f, 0.6f);
        SuperiorUm.sound(level, origin.add(forward.scale(RANGE * 0.5)), SoundEvents.FIRE_AMBIENT, 1.4f, 0.7f);
    }

    // O bônus de dano da arma (o que ela soma ao dano de um soco), sem os efeitos do jogador
    private static float weaponBonus(ItemStack weapon) {
        if (weapon.isEmpty()) {
            return 0.0f;
        }
        float[] bonus = {0.0f};
        weapon.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.value() == Attributes.ATTACK_DAMAGE.value()
                    && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) {
                bonus[0] += (float) modifier.amount();
            }
        });
        return Math.max(0.0f, bonus[0]);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (SLASHES.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        for (Iterator<Map.Entry<UUID, Slash>> it = SLASHES.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Slash> entry = it.next();
            Slash slash = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || player.level() != slash.level || ++slash.ticks > SWEEP_TICKS) {
                it.remove();
                continue;
            }
            advance(player, slash);
        }
    }

    // A frente do corte avança: quem ela alcança neste tick é cortado
    private static void advance(ServerPlayer player, Slash slash) {
        double front = RANGE * slash.ticks / SWEEP_TICKS;
        double feetY = slash.origin.y - player.getBbHeight() * 0.55;
        AABB area = new AABB(slash.origin.x - front, feetY - BELOW, slash.origin.z - front,
                slash.origin.x + front, feetY + ABOVE, slash.origin.z + front);
        List<LivingEntity> targets = slash.level.getEntitiesOfClass(LivingEntity.class, area,
                living -> !slash.hit.contains(living.getUUID()) && SuperiorUm.isFoe(player, living));
        for (LivingEntity target : targets) {
            Vec3 center = target.getBoundingBox().getCenter();
            Vec3 flat = new Vec3(center.x - slash.origin.x, 0.0, center.z - slash.origin.z);
            double distance = flat.length() - target.getBbWidth() * 0.5;
            if (distance > front) {
                continue;
            }
            // Colado nela vale sempre; mais longe, só dentro do arco
            if (flat.lengthSqr() > 1.0 && flat.normalize().dot(slash.forward) < HALF_ANGLE_COS) {
                continue;
            }
            if (!canSee(slash, target)) {
                continue;
            }
            slash.hit.add(target.getUUID());
            cut(player, slash, target, flat);
        }
        ParticleBatch batch = new ParticleBatch(slash.level);
        // As brasas roxas na frente do corte
        for (int i = 0; i < 6; i++) {
            double angle = Math.toRadians((slash.level.random.nextDouble() * 2.0 - 1.0) * MoonSlashEntity.HALF_ANGLE);
            Vec3 dir = rotateY(slash.forward, angle);
            Vec3 at = slash.origin.add(dir.scale(front));
            batch.add(SuperiorUm.LILAC_DUST, at.x, at.y, at.z, 1, 0.15, 0.1, 0.15, 0.0);
            if (i % 2 == 0) {
                batch.add(ParticleTypes.SOUL_FIRE_FLAME, at.x, at.y, at.z, 1, 0.1, 0.05, 0.1, 0.01);
            }
        }
        batch.send();
    }

    // Do olho dela até o corpo do alvo, sem bloco no meio
    private static boolean canSee(Slash slash, LivingEntity target) {
        Vec3[] points = {target.getBoundingBox().getCenter(), target.getEyePosition(), target.position().add(0.0, 0.2, 0.0)};
        for (Vec3 point : points) {
            if (slash.level.clip(new ClipContext(slash.eye, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                    target)).getType() == HitResult.Type.MISS) {
                return true;
            }
        }
        return false;
    }

    private static void cut(ServerPlayer player, Slash slash, LivingEntity target, Vec3 flat) {
        DamageSource source = SuperiorUm.damage(player, SuperiorUm.OUROBOROS_DAMAGE);
        if (!DarkSlayer.strike(target, source, WeaponSkills.damage(player, slash.weapon, target, slash.damage))) {
            return;
        }
        if (slash.weapon.getItem() instanceof EnvySwordItem) {
            EnvySwordItem.blind(target, player);
        }
        target.addEffect(new MobEffectInstance(MobEffects.WITHER, WITHER_TICKS, 0, false, true, true), player);
        double resistance = Math.max(0.0, 1.0 - target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
        Vec3 push = flat.lengthSqr() > 1.0E-4 ? flat.normalize() : slash.forward;
        target.push(push.x * PUSH * resistance, 0.15 * resistance, push.z * PUSH * resistance);
        target.hurtMarked = true;
        WeaponSkills.afterHit(player, slash.weapon, target, push);
        Vec3 at = target.getBoundingBox().getCenter();
        slash.level.sendParticles(ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
        slash.level.sendParticles(SuperiorUm.CRIMSON_DUST, at.x, at.y, at.z, 10, 0.3, 0.4, 0.3, 0.0);
        SuperiorUm.sound(slash.level, at, SoundEvents.PLAYER_ATTACK_CRIT, 0.9f, 0.8f);
    }

    private static Vec3 rotateY(Vec3 vector, double angle) {
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        return new Vec3(vector.x * cos - vector.z * sin, vector.y, vector.x * sin + vector.z * cos);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        SLASHES.clear();
    }
}
