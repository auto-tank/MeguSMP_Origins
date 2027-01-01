package com.drigohhh.megusmporigins.inacabado;

import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.registry.abysswalker.AbysswalkerRegistry;
import com.drigohhh.megusmporigins.registry.inacabado.InacabadoRegistry;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import com.drigohhh.megusmporigins.util.PrivateGlowTracker;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// O Fora do Rascunho do Inacabado Evoluído: fora do rascunho ele continua vendo quem ficou, e quem está a até 12 blocos
// ganha um contorno que só ele vê, através de qualquer parede: todos os jogadores e criaturas, aliados também. Os aliados
// (MediadorAllies) só aparecem: não podem ser marcados, e a mira passa por eles até quem estiver atrás.
// - A tecla, lá fora: um toque volta ao rascunho, como antes; segurar (a partir de HOLD_TICKS) marca. Enquanto ele segura,
//   quem fica na mira por AIM_TICKS é marcado, um depois do outro, até três; soltar não o traz de volta.
// - Ao voltar (o segundo toque ou o Traço de Retorno), os marcados que ainda existem, onde estiverem, ficam com Lentidão
//   II por 5s. Morrer ou sair do jogo lá fora não solta a Lentidão.
// O OutOfDraft chama tudo daqui; nada aqui roda para o Inacabado sem evolução.
final class DraftMarks {
    static final double RANGE = 12.0;
    static final int MAX_MARKS = 3;
    private static final int SLOW_TICKS = 5 * 20;
    private static final int SLOW_AMPLIFIER = 1;

    // Solta antes disso é um toque (o mesmo tempo da Lâmina Ilusória do Dark Slayer)
    private static final int HOLD_TICKS = 8;
    private static final int AIM_TICKS = 4;
    private static final int SCAN_INTERVAL = 5;
    // Folga em volta do alvo, para não precisar de mira perfeita
    private static final double AIM_MARGIN = 0.3;

    // No mundo sem cor só sobra o claro e o escuro: cinza para quem está perto, branco para quem foi marcado
    private static final PrivateGlowTracker NEAR =
            new PrivateGlowTracker("megusmp_origins_draft_near", ChatFormatting.DARK_GRAY);
    private static final PrivateGlowTracker MARKED =
            new PrivateGlowTracker("megusmp_origins_draft_marked", ChatFormatting.WHITE);
    private static final ParticleOptions SCRIBBLE = new DustParticleOptions(new Vector3f(1.0f, 1.0f, 1.0f), 0.8f);

    private static final class Sketch {
        final List<LivingEntity> marked = new ArrayList<>();
        List<LivingEntity> near = List.of();
        int ticks;
        // Há quantos ticks a tecla está segura (-1: solta, ou ainda a do toque que o tirou do rascunho)
        int held = -1;
        @Nullable LivingEntity aimed;
        int aimedFor;
    }

    private static final Map<UUID, Sketch> ACTIVE = PlayerMemory.untilLogout();

    private DraftMarks() {}

    static void start(ServerPlayer player) {
        if (ParadoxHeart.isEvolved(player)) {
            ACTIVE.put(player.getUUID(), new Sketch());
        }
    }

    // Ele vê quem ficou no rascunho (e não a visão vazia da versão sem evolução)
    static boolean isWatching(ServerPlayer player) {
        return ACTIVE.containsKey(player.getUUID());
    }

    // A tecla foi apertada lá fora. true = só dá para saber se é um toque ou se ele vai marcar quando ela for solta
    static boolean press(ServerPlayer player) {
        Sketch sketch = ACTIVE.get(player.getUUID());
        if (sketch == null || !SkillKeyPayload.isHeld(player)) {
            return false;
        }
        sketch.held = 0;
        return true;
    }

    // true = a tecla foi só um toque: hora de voltar
    static boolean tick(ServerPlayer player) {
        Sketch sketch = ACTIVE.get(player.getUUID());
        if (sketch == null) {
            return false;
        }
        if (sketch.held >= 0) {
            if (!SkillKeyPayload.isHeld(player)) {
                boolean tap = sketch.held < HOLD_TICKS;
                sketch.held = -1;
                sketch.aimed = null;
                if (tap) {
                    return true;
                }
            } else if (++sketch.held >= HOLD_TICKS) {
                aim(player, sketch);
            }
        }
        if (sketch.ticks++ % SCAN_INTERVAL == 0) {
            scan(player, sketch);
        }
        long now = player.level().getGameTime();
        NEAR.tick(player, now);
        MARKED.tick(player, now);
        return false;
    }

    private static void scan(ServerPlayer player, Sketch sketch) {
        sketch.marked.removeIf(target -> !target.isAlive());
        sketch.near = player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(RANGE),
                target -> canSee(player, target));
        showGlow(player, sketch);
        // Quem já tem um time no servidor brilha na cor dele (PrivateGlowTracker): o rabisco na cabeça diz quem foi
        // marcado mesmo assim
        for (LivingEntity target : sketch.marked) {
            if (target.level() == player.level() && !isHidden(target)) {
                player.serverLevel().sendParticles(player, SCRIBBLE, true, target.getX(),
                        target.getY() + target.getBbHeight() + 0.35, target.getZ(), 5, 0.15, 0.06, 0.15, 0.0);
            }
        }
    }

    private static void showGlow(ServerPlayer player, Sketch sketch) {
        // Primeiro apaga o cinza de quem acabou de ser marcado
        NEAR.show(player, sketch.near.stream().filter(target -> !sketch.marked.contains(target)).toList());
        MARKED.show(player, sketch.marked.stream().filter(target -> !isHidden(target)).toList());
    }

    private static boolean canSee(ServerPlayer player, LivingEntity target) {
        return target != player && target.isAlive() && !target.isSpectator() && !(target instanceof ArmorStand)
                && !isHidden(target) && target.distanceToSqr(player) <= RANGE * RANGE;
    }

    private static boolean canMark(ServerPlayer player, LivingEntity target) {
        return target.isAlive() && !(target instanceof Player other && other.isCreative())
                && !MediadorAllies.isAlly(player, target);
    }

    // Também fora do rascunho, ou no Abyss Veil: ninguém o vê nem o alcança
    private static boolean isHidden(LivingEntity target) {
        return target.hasEffect(InacabadoRegistry.OUT_OF_DRAFT) || target.hasEffect(AbysswalkerRegistry.ABYSS_VEIL);
    }

    private static void aim(ServerPlayer player, Sketch sketch) {
        if (sketch.held == HOLD_TICKS) {
            player.displayClientMessage(Component.translatable(sketch.marked.size() < MAX_MARKS
                    ? "message.megusmp_origins.out_of_draft.marking" : "message.megusmp_origins.out_of_draft.full",
                    sketch.marked.size(), MAX_MARKS).withStyle(ChatFormatting.GRAY), true);
        }
        LivingEntity target = sketch.marked.size() < MAX_MARKS ? inSight(player, sketch.near) : null;
        if (target == null || sketch.marked.contains(target)) {
            sketch.aimed = null;
            return;
        }
        if (target != sketch.aimed) {
            sketch.aimed = target;
            sketch.aimedFor = 0;
        }
        if (++sketch.aimedFor < AIM_TICKS) {
            return;
        }
        sketch.aimed = null;
        sketch.marked.add(target);
        showGlow(player, sketch);
        player.displayClientMessage(Component.translatable("message.megusmp_origins.out_of_draft.marked",
                target.getDisplayName(), sketch.marked.size(), MAX_MARKS).withStyle(ChatFormatting.WHITE), true);
        // Só ele ouve: o lápis riscando
        player.playNotifySound(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.PLAYERS, 1.0f, 1.2f);
    }

    // O mais perto na linha da mira que pode ser marcado, com paredes (ou aliados) no meio ou não
    @Nullable
    private static LivingEntity inSight(ServerPlayer player, List<LivingEntity> near) {
        Vec3 eye = player.getEyePosition();
        // Um alvo grande a 12 blocos pode ter o corpo um pouco além deles
        Vec3 end = eye.add(player.getLookAngle().scale(RANGE + 4.0));
        LivingEntity closest = null;
        double closestSqr = Double.MAX_VALUE;
        for (LivingEntity target : near) {
            if (!canMark(player, target)) {
                continue;
            }
            AABB box = target.getBoundingBox().inflate(AIM_MARGIN);
            Vec3 hit = box.contains(eye) ? eye : box.clip(eye, end).orElse(null);
            if (hit != null && hit.distanceToSqr(eye) < closestSqr) {
                closestSqr = hit.distanceToSqr(eye);
                closest = target;
            }
        }
        return closest;
    }

    // Acabou. returned = ele voltou ao rascunho (e não morreu): os marcados sentem o peso
    static void finish(ServerPlayer player, boolean returned) {
        Sketch sketch = ACTIVE.remove(player.getUUID());
        if (sketch == null) {
            return;
        }
        NEAR.clear(player);
        MARKED.clear(player);
        if (!returned) {
            return;
        }
        for (LivingEntity target : sketch.marked) {
            if (!target.isAlive() || isHidden(target)) {
                continue;
            }
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SLOW_TICKS, SLOW_AMPLIFIER), player);
            if (target.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.SQUID_INK, target.getX(), target.getY() + 0.2, target.getZ(),
                        12, 0.3, 0.1, 0.3, 0.02);
                level.playSound(null, target.getX(), target.getY(), target.getZ(),
                        SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.PLAYERS, 0.8f, 0.6f);
            }
        }
    }

    // Ele saiu do jogo: o cliente esquece os contornos e os times
    static void forget(ServerPlayer player) {
        ACTIVE.remove(player.getUUID());
        NEAR.forget(player.getUUID());
        MARKED.forget(player.getUUID());
    }
}
