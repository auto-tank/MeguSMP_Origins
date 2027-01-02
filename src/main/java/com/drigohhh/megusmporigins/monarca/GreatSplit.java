package com.drigohhh.megusmporigins.monarca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.darkslayer.DarkSlayer;
import com.drigohhh.megusmporigins.entity.monarca.GreatSplitEntity;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.skillclock.Cooldowns;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

// Great Split: Horizontal, o corte do Spectral Mist (a tecla 4 de novo, com a Mimicry na mão; ver SpectralMist): um só
// golpe largo na horizontal, para a frente dele. O dano sai todo no mesmo tick do aperto, sem projétil nem nada que
// dependa do servidor estar em dia; a GreatSplitEntity é só o desenho.
// - BASE_DAMAGE (5,5 corações, o mesmo da Mimicry) + DAMAGE_PER_BEAST (1) por besta absorvida: de 13 a 23 de dano, mais
//   os encantamentos de dano da Mimicry (a Força não conta). Respeita a armadura, como os golpes da espada.
// - Alcança RANGE blocos, num arco de ±HALF_ANGLE graus, de um bloco abaixo dos pés a 3,5 acima, sem atravessar paredes
//   (ele precisa ver o alvo). Poupa os aliados. Quem é cortado é empurrado.
// - Recarga: COOLDOWN_TICKS (15s), só na memória. É maior que o tempo que a forma aguenta sem dano: o corte sozinho não a
//   segura.
public final class GreatSplit {
    public static final ResourceKey<DamageType> DAMAGE =
            ResourceKey.create(Registries.DAMAGE_TYPE, MeguSMPOrigins.id("great_split"));
    private static final int COOLDOWN_TICKS = 15 * 20;
    private static final float BASE_DAMAGE = 11.0f;
    private static final float DAMAGE_PER_BEAST = 2.0f;
    private static final double RANGE = GreatSplitEntity.RANGE;
    private static final double HALF_ANGLE_COS = Math.cos(Math.toRadians(GreatSplitEntity.HALF_ANGLE));
    private static final double BELOW = 1.0;
    private static final double ABOVE = 3.5;
    private static final double PUSH = 0.9;
    private static final String NAME = "Great Split: Horizontal";

    private static final Cooldowns COOLDOWN = new Cooldowns();

    private GreatSplit() {}

    static void use(ServerPlayer player, int absorbed) {
        long left = COOLDOWN.remaining(player);
        if (left > 0L) {
            player.displayClientMessage(Component.literal(NAME + " em recarga: " + (left + 19) / 20 + "s")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        COOLDOWN.start(player, COOLDOWN_TICKS);

        ServerLevel level = player.serverLevel();
        float yaw = player.getYRot();
        double radians = Math.toRadians(yaw);
        Vec3 forward = new Vec3(-Math.sin(radians), 0.0, Math.cos(radians));
        Vec3 origin = player.position().add(0.0, player.getBbHeight() * 0.6, 0.0);
        GreatSplitEntity.spawn(level, origin, yaw);
        DarkSlayer.swingYamato(player);
        DarkSlayer.sound(level, origin, SoundEvents.PLAYER_ATTACK_SWEEP, 2.0f, 0.5f);
        DarkSlayer.sound(level, origin, SoundEvents.TRIDENT_RIPTIDE_3.value(), 1.2f, 0.7f);
        DarkSlayer.sound(level, origin, SoundEvents.WARDEN_ATTACK_IMPACT, 1.5f, 0.6f);

        float damage = BASE_DAMAGE + DAMAGE_PER_BEAST * absorbed;
        ItemStack weapon = player.getMainHandItem();
        ParticleBatch batch = new ParticleBatch(level);
        AABB area = new AABB(player.getX() - RANGE, player.getY() - BELOW, player.getZ() - RANGE,
                player.getX() + RANGE, player.getY() + ABOVE, player.getZ() + RANGE);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area,
                living -> MediadorAllies.isHarmableFoe(player, living) && isInArc(player, forward, living))) {
            cut(player, weapon, target, forward, damage, batch);
        }
        // As brasas na borda do corte
        for (int i = -6; i <= 6; i++) {
            double angle = Math.toRadians(i / 6.0 * GreatSplitEntity.HALF_ANGLE * 0.95);
            double x = forward.x * Math.cos(angle) - forward.z * Math.sin(angle);
            double z = forward.x * Math.sin(angle) + forward.z * Math.cos(angle);
            double r = RANGE * (0.75 + 0.2 * level.random.nextDouble());
            batch.add(ParticleTypes.SOUL_FIRE_FLAME, origin.x + x * r, origin.y, origin.z + z * r, 2, 0.3, 0.1, 0.3, 0.02);
        }
        batch.send();
    }

    // Colado nele vale sempre; mais longe, só dentro do arco. E ele precisa ver o alvo
    private static boolean isInArc(ServerPlayer player, Vec3 forward, LivingEntity target) {
        Vec3 flat = target.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
        if (flat.length() - target.getBbWidth() * 0.5 > RANGE
                || flat.lengthSqr() > 1.0 && flat.normalize().dot(forward) < HALF_ANGLE_COS) {
            return false;
        }
        for (Vec3 point : new Vec3[]{target.getBoundingBox().getCenter(), target.getEyePosition(),
                target.position().add(0.0, 0.2, 0.0)}) {
            if (player.level().clip(new ClipContext(player.getEyePosition(), point, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, target)).getType() == HitResult.Type.MISS) {
                return true;
            }
        }
        return false;
    }

    private static void cut(ServerPlayer player, ItemStack weapon, LivingEntity target, Vec3 forward, float damage,
                            ParticleBatch batch) {
        ServerLevel level = player.serverLevel();
        DamageSource source = DarkSlayer.damage(player, DAMAGE, player);
        if (!DarkSlayer.strike(target, source, EnchantmentHelper.modifyDamage(level, weapon, target, source, damage))) {
            return;
        }
        Vec3 away = target.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
        away = away.lengthSqr() > 1.0E-4 ? away.normalize() : forward;
        double push = PUSH * Math.max(0.0, 1.0 - target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
        target.push(away.x * push, 0.3 * push, away.z * push);
        target.hurtMarked = true;
        Vec3 at = target.getBoundingBox().getCenter();
        batch.add(ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
        batch.add(DarkSlayer.CYAN_DUST, at.x, at.y, at.z, 12, 0.3, 0.4, 0.3, 0.0);
        batch.add(ParticleTypes.SOUL, at.x, at.y, at.z, 4, 0.2, 0.3, 0.2, 0.05);
        DarkSlayer.sound(level, at, SoundEvents.PLAYER_ATTACK_CRIT, 1.0f, 0.6f);
    }

    // Só a recarga, e só na forma
    public static void syncClock(ServerPlayer player) {
        SkillClocks.sync(player, SkillClock.GREAT_SPLIT, MistBar.isEvolved(player) && SpectralMist.isInForm(player),
                0L, 0, 0L, 0, COOLDOWN.end(player), COOLDOWN_TICKS);
    }
}
