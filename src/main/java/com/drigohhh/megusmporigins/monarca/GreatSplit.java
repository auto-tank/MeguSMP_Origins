package com.drigohhh.megusmporigins.monarca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.darkslayer.DarkSlayer;
import com.drigohhh.megusmporigins.entity.monarca.GreatSplitEntity;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import com.drigohhh.megusmporigins.skillclock.Cooldowns;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import com.drigohhh.megusmporigins.util.WeaponSkills;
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
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.UUID;

// Great Split: Horizontal, o corte do Spectral Mist (a tecla 4 de novo, com a Mimicry na mão; ver SpectralMist): um só
// golpe largo na horizontal, para a frente dele.
// - Preparação de WINDUP_TICKS (1s): o aperto toca o "Goodbye" (todos em volta ouvem, dá tempo de reagir), o sapato
//   escorrega logo antes, e o corte sai no fim, para onde ele estiver olhando nessa hora. O dano sai todo nesse tick,
//   sem projétil; a GreatSplitEntity é só o desenho. Guardar a Mimicry ou perder a forma no meio cancela o corte, sem
//   gastar a recarga.
// - BASE_DAMAGE (7 corações: 1,5 a mais que a Mimicry, para compensar a preparação) + DAMAGE_PER_BEAST (1 coração) por
//   besta absorvida: de 16 a 26 de dano, com os encantamentos da Mimicry (WeaponSkills; a Força não conta). Respeita a
//   armadura, como os golpes da espada.
// - Alcança RANGE blocos, num arco de ±HALF_ANGLE graus, de um bloco abaixo dos pés a 3,5 acima, sem atravessar paredes
//   (ele precisa ver o alvo). Poupa os aliados. Quem é cortado é empurrado.
// - Recarga: COOLDOWN_TICKS (15s), contada do corte, só na memória. É maior que o tempo que a forma aguenta sem dano: o
//   corte sozinho não a segura.
public final class GreatSplit {
    public static final ResourceKey<DamageType> DAMAGE =
            ResourceKey.create(Registries.DAMAGE_TYPE, MeguSMPOrigins.id("great_split"));
    private static final int COOLDOWN_TICKS = 15 * 20;
    // O "Goodbye" no aperto, o sapato escorregando em SLIDE_TICKS (depois da voz) e o corte em WINDUP_TICKS
    private static final int WINDUP_TICKS = 20;
    private static final int SLIDE_TICKS = 13;
    private static final float BASE_DAMAGE = 14.0f;
    private static final float DAMAGE_PER_BEAST = 2.0f;
    private static final double RANGE = GreatSplitEntity.RANGE;
    private static final double HALF_ANGLE_COS = Math.cos(Math.toRadians(GreatSplitEntity.HALF_ANGLE));
    private static final double BELOW = 1.0;
    private static final double ABOVE = 3.5;
    private static final double PUSH = 0.9;
    private static final String NAME = "Great Split: Horizontal";

    private static final Cooldowns COOLDOWN = new Cooldowns();

    // Só no servidor: o corte sendo preparado por cada um
    private static final class Windup {
        final long start;
        boolean slid;

        Windup(long start) {
            this.start = start;
        }
    }

    private static final Map<UUID, Windup> WINDUPS = PlayerMemory.untilLogout();

    private GreatSplit() {}

    static void use(ServerPlayer player) {
        if (WINDUPS.containsKey(player.getUUID())) {
            return;
        }
        long left = COOLDOWN.remaining(player);
        if (left > 0L) {
            player.displayClientMessage(Component.literal(NAME + " em recarga: " + (left + 19) / 20 + "s")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        WINDUPS.put(player.getUUID(), new Windup(player.level().getGameTime()));
        DarkSlayer.sound(player.serverLevel(), player.position(), MonarcaRegistry.GREAT_SPLIT_GOODBYE.get(), 1.0f, 1.0f);
    }

    // A cada tick na forma (SpectralMist.tickForm): o sapato escorregando e, no fim da preparação, o corte
    static void tick(ServerPlayer player, int absorbed) {
        Windup windup = WINDUPS.get(player.getUUID());
        if (windup == null) {
            return;
        }
        if (!Mimicry.isDrawn(player)) {
            cancel(player);
            return;
        }
        long elapsed = player.level().getGameTime() - windup.start;
        if (!windup.slid && elapsed >= SLIDE_TICKS) {
            windup.slid = true;
            DarkSlayer.sound(player.serverLevel(), player.position(), MonarcaRegistry.GREAT_SPLIT_SLIDE.get(), 1.0f, 1.0f);
        }
        if (elapsed >= WINDUP_TICKS) {
            WINDUPS.remove(player.getUUID());
            COOLDOWN.start(player, COOLDOWN_TICKS);
            split(player, absorbed);
        }
    }

    // A forma acabou (ou a Mimicry saiu da mão) antes do corte: nada sai e a recarga não começa
    static void cancel(ServerPlayer player) {
        WINDUPS.remove(player.getUUID());
    }

    private static void split(ServerPlayer player, int absorbed) {
        ServerLevel level = player.serverLevel();
        float yaw = player.getYRot();
        double radians = Math.toRadians(yaw);
        Vec3 forward = new Vec3(-Math.sin(radians), 0.0, Math.cos(radians));
        Vec3 origin = player.position().add(0.0, player.getBbHeight() * 0.6, 0.0);
        GreatSplitEntity.spawn(level, origin, yaw);
        DarkSlayer.swingYamato(player);
        DarkSlayer.sound(level, origin, MonarcaRegistry.GREAT_SPLIT_CUT.get(), 1.0f, 1.0f);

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
        if (!DarkSlayer.strike(target, source, WeaponSkills.damage(player, weapon, target, damage))) {
            return;
        }
        Vec3 away = target.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
        away = away.lengthSqr() > 1.0E-4 ? away.normalize() : forward;
        double push = PUSH * Math.max(0.0, 1.0 - target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
        target.push(away.x * push, 0.3 * push, away.z * push);
        target.hurtMarked = true;
        WeaponSkills.afterHit(player, weapon, target, away);
        Vec3 at = target.getBoundingBox().getCenter();
        batch.add(ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
        batch.add(DarkSlayer.CYAN_DUST, at.x, at.y, at.z, 12, 0.3, 0.4, 0.3, 0.0);
        batch.add(ParticleTypes.SOUL, at.x, at.y, at.z, 4, 0.2, 0.3, 0.2, 0.05);
        DarkSlayer.sound(level, at, SoundEvents.PLAYER_ATTACK_CRIT, 1.0f, 0.6f);
    }

    // A preparação e a recarga, só na forma
    public static void syncClock(ServerPlayer player) {
        Windup windup = WINDUPS.get(player.getUUID());
        SkillClocks.sync(player, SkillClock.GREAT_SPLIT, MistBar.isEvolved(player) && SpectralMist.isInForm(player),
                windup == null ? 0L : windup.start + WINDUP_TICKS, WINDUP_TICKS, 0L, 0, COOLDOWN.end(player),
                COOLDOWN_TICKS);
    }
}
