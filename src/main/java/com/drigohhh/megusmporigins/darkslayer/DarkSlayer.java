package com.drigohhh.megusmporigins.darkslayer;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.fragmentodragao.DragonFragment;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.network.AfterimagePayload;
import com.drigohhh.megusmporigins.network.DarkSlayerSwingPayload;
import com.drigohhh.megusmporigins.registry.darkslayer.DarkSlayerRegistry;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.Optional;

// O que as skills do Dark Slayer dividem: a marca da origem, os tipos de dano, o golpe das skills, a mira e os efeitos
// (o brilho azul da Yamato, o golpe com a Yamato e a imagem residual)
public final class DarkSlayer {
    public static final ResourceKey<DamageType> JUDGEMENT_CUT_DAMAGE = damageKey("judgement_cut");
    public static final ResourceKey<DamageType> ILLUSORY_BLADE_DAMAGE = damageKey("illusory_blade");

    // O azul da Yamato (o brilho frio da lâmina, as lâminas ilusórias, os cortes)
    public static final DustParticleOptions CYAN_DUST = new DustParticleOptions(new Vector3f(0.45f, 0.85f, 1.0f), 1.0f);
    public static final DustParticleOptions DEEP_BLUE_DUST = new DustParticleOptions(new Vector3f(0.12f, 0.3f, 0.95f), 1.4f);
    public static final DustParticleOptions WHITE_DUST = new DustParticleOptions(new Vector3f(0.9f, 0.97f, 1.0f), 0.8f);

    private DarkSlayer() {}

    private static ResourceKey<DamageType> damageKey(String name) {
        return ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, name));
    }

    // Vale nos dois lados: o atributo é sincronizado
    public static boolean isDarkSlayer(Player player) {
        return player.getAttributeValue(DarkSlayerRegistry.DARK_SLAYER) > 0;
    }

    // ===== Dano =====

    // O golpe de uma skill. Os tipos de dano do Dark Slayer ignoram a invulnerabilidade de quem acabou de levar dano
    // (bypasses_cooldown, para os cortes seguidos contarem), e o tempo de invulnerabilidade do alvo volta a ser o de
    // antes: a skill não protege o alvo do próximo golpe de espada, nem tira a proteção que ele já tinha.
    public static boolean strike(LivingEntity target, DamageSource source, float amount) {
        int before = target.invulnerableTime;
        boolean hurt = target.hurt(source, amount);
        target.invulnerableTime = before;
        return hurt;
    }

    public static DamageSource damage(ServerPlayer player, ResourceKey<DamageType> type, @Nullable Entity direct) {
        return DragonFragment.damage(player.level(), type, direct != null ? direct : player, player);
    }

    // ===== Mira =====

    // O que está na mira até range blocos: o inimigo (com uma folga em volta dele, para não precisar de mira perfeita),
    // senão o bloco, senão o ponto no fim do alcance
    public record Aim(Vec3 point, @Nullable LivingEntity target, boolean hitBlock) {}

    public static Aim aim(ServerPlayer player, double range, float entityMargin) {
        ServerLevel level = player.serverLevel();
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0f);
        Vec3 end = eye.add(look.scale(range));
        BlockHitResult block = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        boolean hitBlock = block.getType() != HitResult.Type.MISS;
        Vec3 limit = hitBlock ? block.getLocation() : end;
        // O inimigo mais perto na linha da mira (também o que está colado no jogador, com o olho dentro da folga)
        LivingEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Entity candidate : level.getEntities(player, new AABB(eye, limit).inflate(entityMargin + 1.0),
                candidate -> candidate instanceof LivingEntity living && MediadorAllies.isHarmableFoe(player, living))) {
            AABB box = candidate.getBoundingBox().inflate(entityMargin);
            double distance;
            if (box.contains(eye)) {
                distance = 0.0;
            } else {
                Optional<Vec3> hit = box.clip(eye, limit);
                if (hit.isEmpty()) {
                    continue;
                }
                distance = eye.distanceToSqr(hit.get());
            }
            if (distance < bestDistance) {
                bestDistance = distance;
                best = (LivingEntity) candidate;
            }
        }
        if (best != null) {
            return new Aim(best.getBoundingBox().getCenter(), best, false);
        }
        return new Aim(limit, null, hitBlock);
    }

    // ===== Efeitos =====

    // O golpe de uma skill com a mão da Yamato: os outros veem pelo pacote do vanilla; o próprio jogador, pelo
    // DarkSlayerSwingPayload (o pacote do vanilla, de volta para ele, faria o cliente mandar outro golpe e zerar a força
    // do ataque)
    public static void swingYamato(ServerPlayer player) {
        player.swing(InteractionHand.MAIN_HAND, false);
        PacketDistributor.sendToPlayer(player, DarkSlayerSwingPayload.INSTANCE);
    }

    // A imagem residual azul que fica para trás (vista por todos por perto e pelo próprio jogador)
    public static void afterimage(ServerPlayer player, Vec3 position) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new AfterimagePayload(player.getId(),
                position.x, position.y, position.z, player.yBodyRot, player.getYHeadRot(), player.getXRot()));
    }

    public static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
    }
}
