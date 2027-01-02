package com.drigohhh.megusmporigins.darkslayer;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.darkslayer.JudgementCutEntity;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.darkslayer.DarkSlayerRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.WeaponSkills;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

// Judgement Cut (o poder do NeoOrigins só roda /megusmp_origins_judgement_cut), só com a Yamato desembainhada:
// - o primeiro aperto dá um backdash de ~1 bloco para trás e, no meio dele, o primeiro corte;
// - cada corte acerta o ponto mirado a até 24 blocos (o inimigo na mira, senão o bloco, senão o fim do alcance): uma
//   distorção de cortes de 2,5 blocos de raio que dá 8 de dano a cada inimigo dentro dela (aliados do FTB Teams não),
//   com os encantamentos da Yamato (WeaponSkills; é só com a Repulsão que os cortes empurram);
// - apertar de novo em até 0,5s depois de um corte faz mais um, até 3. Um aperto no meio do backdash ou colado no corte
//   anterior fica guardado e sai logo em seguida;
// - a recarga de 6s começa quando a sequência acaba (depois do 3º corte, ou 0,5s depois do último sem aperto novo).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class JudgementCut {
    public static final int MAX_CUTS = 3;
    public static final int COMBO_WINDOW = 10;
    public static final int COOLDOWN_TICKS = 6 * 20;
    public static final float DAMAGE = 8.0f;
    public static final double RANGE = 24.0;
    public static final double RADIUS = 2.5;
    // O primeiro corte sai no meio do backdash; os seguintes, no mínimo esse intervalo depois do anterior
    private static final int FIRST_CUT_DELAY = 3;
    private static final int MIN_GAP = 4;
    private static final double BACKDASH_SPEED = 0.24;

    private static final class Combo {
        int cuts;
        long lastCut;
        // gameTime do próximo corte já pedido (0 = nenhum) e quantos apertos estão guardados depois dele
        long pendingAt;
        int queued;
    }

    private static final Map<UUID, Combo> COMBOS = new HashMap<>();

    private JudgementCut() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_judgement_cut")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    press(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    public static void press(ServerPlayer player) {
        if (!DarkSlayer.isDarkSlayer(player) || !SkillClocks.freshPress(player, SkillClock.JUDGEMENT_CUT)
                || player.isSpectator() || !player.isAlive()) {
            return;
        }
        long now = player.level().getGameTime();
        Combo combo = COMBOS.get(player.getUUID());
        if (combo != null) {
            if (combo.cuts + (combo.pendingAt != 0 ? 1 : 0) + combo.queued >= MAX_CUTS) {
                return;
            }
            if (combo.pendingAt == 0) {
                combo.pendingAt = Math.max(now, combo.lastCut + MIN_GAP);
            } else {
                combo.queued++;
            }
            return;
        }
        if (!Yamato.isDrawn(player)) {
            player.displayClientMessage(Component.translatable("message.megusmp_origins.judgement_cut.needs_yamato")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (SkillClocks.refuseIfCooling(player, player.getData(DarkSlayerRegistry.JUDGEMENT_CUT_USED), COOLDOWN_TICKS,
                "Judgement Cut")) {
            return;
        }
        combo = new Combo();
        combo.pendingAt = now + FIRST_CUT_DELAY;
        COMBOS.put(player.getUUID(), combo);
        backdash(player);
    }

    // Um salto curto para trás, de costas para onde ele mira (no ar, um pequeno impulso que segura a queda)
    private static void backdash(ServerPlayer player) {
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0.0, look.z);
        if (flat.lengthSqr() < 1.0E-4) {
            double yaw = Math.toRadians(player.getYRot());
            flat = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
        }
        Vec3 back = flat.normalize().scale(-BACKDASH_SPEED);
        DarkSlayer.afterimage(player, player.position());
        player.setDeltaMovement(back.x, player.onGround() ? 0.24 : 0.12, back.z);
        player.hurtMarked = true;

        ServerLevel level = player.serverLevel();
        level.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.1, player.getZ(), 6, 0.25, 0.02, 0.25, 0.02);
        level.sendParticles(DarkSlayer.CYAN_DUST, player.getX(), player.getY() + 1.0, player.getZ(), 10, 0.3, 0.5, 0.3, 0.0);
        DarkSlayer.sound(level, player.position(), SoundEvents.ILLUSIONER_MIRROR_MOVE, 0.6f, 1.6f);
        DarkSlayer.sound(level, player.position(), SoundEvents.ARMOR_EQUIP_CHAIN.value(), 0.8f, 1.8f);
    }

    // Um corte: o dano na hora, a distorção no ponto mirado (JudgementCutEntity) e os efeitos
    private static void cut(ServerPlayer player, int index) {
        ServerLevel level = player.serverLevel();
        DarkSlayer.Aim aim = DarkSlayer.aim(player, RANGE, 1.0f);
        Vec3 center = aim.point();
        if (aim.target() == null && aim.hitBlock()) {
            // Encostado no bloco a esfera ficaria metade dentro dele
            center = center.subtract(player.getLookAngle().scale(0.6));
        }

        DamageSource source = DarkSlayer.damage(player, DarkSlayer.JUDGEMENT_CUT_DAMAGE, null);
        ItemStack yamato = player.getMainHandItem();
        final Vec3 point = center;
        AABB area = new AABB(point, point).inflate(RADIUS);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area,
                living -> living.getBoundingBox().distanceToSqr(point) <= RADIUS * RADIUS
                        && MediadorAllies.isHarmableFoe(player, living))) {
            if (DarkSlayer.strike(target, source, WeaponSkills.damage(player, yamato, target, DAMAGE))) {
                WeaponSkills.afterHit(player, yamato, target, target.position().subtract(player.position()));
                Vec3 at = target.getBoundingBox().getCenter();
                level.sendParticles(ParticleTypes.ENCHANTED_HIT, at.x, at.y, at.z, 12, 0.3, 0.4, 0.3, 0.3);
                level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 6, 0.2, 0.3, 0.2, 0.2);
            }
        }

        JudgementCutEntity.spawn(level, point, index);
        // No ponto: o estalo do espaço sendo cortado (vidro e ametista agudos) e as lâminas varrendo
        level.sendParticles(ParticleTypes.FLASH, point.x, point.y, point.z, 1, 0.0, 0.0, 0.0, 0.0);
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, point.x, point.y, point.z, 4, 1.0, 0.8, 1.0, 0.0);
        level.sendParticles(DarkSlayer.CYAN_DUST, point.x, point.y, point.z, 30, 1.2, 1.2, 1.2, 0.0);
        level.sendParticles(DarkSlayer.DEEP_BLUE_DUST, point.x, point.y, point.z, 20, 1.6, 1.6, 1.6, 0.0);
        level.sendParticles(ParticleTypes.END_ROD, point.x, point.y, point.z, 10, 0.5, 0.5, 0.5, 0.15);
        DarkSlayer.sound(level, point, SoundEvents.PLAYER_ATTACK_SWEEP, 1.0f, 1.3f + index * 0.1f);
        DarkSlayer.sound(level, point, SoundEvents.GLASS_BREAK, 0.7f, 1.6f + index * 0.1f);
        DarkSlayer.sound(level, point, SoundEvents.AMETHYST_CLUSTER_BREAK, 0.9f, 1.2f);
        // No Dark Slayer: o golpe de iaido e o clique da tsuba
        DarkSlayer.swingYamato(player);
        DarkSlayer.sound(level, player.position(), SoundEvents.TRIDENT_RETURN, 0.5f, 2.0f);
        DarkSlayer.sound(level, player.position(), SoundEvents.IRON_TRAPDOOR_CLOSE, 0.35f, 2.0f);
        Vec3 hand = Yamato.handPosition(player);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, hand.x, hand.y, hand.z, 3, 0.15, 0.15, 0.15, 0.05);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (Iterator<Map.Entry<UUID, Combo>> it = COMBOS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Combo> entry = it.next();
            Combo combo = entry.getValue();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null || !player.isAlive() || player.isSpectator() || !DarkSlayer.isDarkSlayer(player)) {
                it.remove();
                if (player != null && combo.cuts > 0) {
                    player.setData(DarkSlayerRegistry.JUDGEMENT_CUT_USED, player.level().getGameTime());
                }
                continue;
            }
            long now = player.level().getGameTime();
            if (combo.pendingAt != 0 && now >= combo.pendingAt) {
                combo.pendingAt = 0;
                if (Yamato.isDrawn(player)) {
                    combo.cuts++;
                    combo.lastCut = now;
                    cut(player, combo.cuts);
                    if (combo.queued > 0 && combo.cuts < MAX_CUTS) {
                        combo.queued--;
                        combo.pendingAt = now + MIN_GAP;
                    }
                }
                if (combo.pendingAt == 0) {
                    combo.queued = 0;
                }
            }
            boolean windowOver = combo.pendingAt == 0 && (combo.cuts == 0 || now - combo.lastCut > COMBO_WINDOW);
            if (combo.pendingAt == 0 && (combo.cuts >= MAX_CUTS || windowOver || !Yamato.isDrawn(player))) {
                it.remove();
                if (combo.cuts > 0) {
                    player.setData(DarkSlayerRegistry.JUDGEMENT_CUT_USED, now);
                }
            }
        }
    }

    // O relógio acima da fome: só a recarga (chamado pelo DarkSlayerClocks)
    public static long cooldownEnd(ServerPlayer player) {
        long used = player.getData(DarkSlayerRegistry.JUDGEMENT_CUT_USED);
        return used == 0L || COMBOS.containsKey(player.getUUID()) ? 0L : used + COOLDOWN_TICKS;
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Combo combo = COMBOS.remove(player.getUUID());
            if (combo != null && combo.cuts > 0) {
                player.setData(DarkSlayerRegistry.JUDGEMENT_CUT_USED, player.level().getGameTime());
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        COMBOS.clear();
    }
}
