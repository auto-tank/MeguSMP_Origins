package com.drigohhh.megusmporigins.skyborn;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.compat.PlayerReviveCompat;
import com.drigohhh.megusmporigins.entity.skyborn.SkyLanceEntity;
import com.drigohhh.megusmporigins.entity.skyborn.UltimatumBubbleEntity;
import com.drigohhh.megusmporigins.network.SkybornFxPayload;
import com.drigohhh.megusmporigins.registry.skyborn.SkybornRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.DustParticleOptions;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Amanhecer: Ultimato (tecla 4 da Skyborn, só no Evolved: o poder vem no tier 1 da origem; o poder do NeoOrigins só roda
// /megusmp_origins_ultimatum).
// - Só abaixo de MAX_HEALTH (4 corações) e com alguém na mira a até RANGE blocos (jogador ou mob, menos o time).
// - O alvo fica preso numa bolha branca com anéis de runas douradas (UltimatumBubbleEntity), atordoado e flutuando
//   (Stun), e LANCES lanças brancas (SkyLanceEntity, só o desenho) saem de portais de luz dourada (SkybornFx) e o
//   atravessam, uma a cada LANCE_INTERVAL, ficando cravadas nele: cada uma tira, num jogador, a parte dele de
//   PLAYER_TOTAL_FRACTION (80%) da vida máxima (não a atual) dividida pelas lanças, e num mob LANCE_DAMAGE, atravessando armadura e
//   encantamentos e sem a invencibilidade entre um dano e outro (o tipo megusmp_origins:sky_lance), com sangue. As asas dela
//   brilham em dourado enquanto dura. No fim, as lanças se desfazem em luz e a bolha estoura num clarão (burst).
// - Se ele ficar abaixo de 2 corações, as lanças param: um portal enorme abre no céu e uma lança gigante cai dele e o
//   atravessa, finalizando-o de uma vez por todas (sem totem; jogadores não ficam caídos no PlayerRevive), com a coluna
//   de luz, a onda de choque e a tremida (a execução).
// - Se ele sobreviver: WOUND_HEALTH a menos de vida máxima por WOUND_TICKS, com sangue escorrendo por BLOOD_TICKS.
// - Recarga de 3min30 a partir do uso, salva com ela. O relógio (SkillClock.ULTIMATUM) mostra as lanças e a recarga.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Ultimatum {
    private static final float MAX_HEALTH = 8.0f;
    private static final double RANGE = 10.0;
    private static final int LANCES = 20;
    private static final int LANCE_INTERVAL = 4;
    private static final int BARRAGE_TICKS = LANCES * LANCE_INTERVAL;
    // Num mob, cada lança tira LANCE_DAMAGE; num jogador, as lanças juntas tiram PLAYER_TOTAL_FRACTION da vida máxima
    // dele (medida quando o Ultimato começa)
    private static final float LANCE_DAMAGE = 1.0f;
    private static final float PLAYER_TOTAL_FRACTION = 0.8f;
    private static final int LANCE_FLIGHT_TICKS = 3;
    private static final double LANCE_DISTANCE = 3.5;
    private static final double WOUND_HEALTH = -4.0;
    private static final int WOUND_TICKS = 60 * 20;
    private static final int BLOOD_TICKS = 5 * 20;
    private static final int COOLDOWN_TICKS = 210 * 20;
    private static final ResourceLocation WOUND_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "ultimatum_wound");
    private static final float PORTAL_RADIUS = 0.9f;
    // A execução: abaixo de EXECUTE_HEALTH (2 corações), a lança gigante (GIANT_SCALE vezes a normal) cai de GIANT_HEIGHT
    // blocos em GIANT_FALL_TICKS e o finaliza; o Ultimato acaba EXECUTION_TICKS depois de ela começar a cair
    private static final float EXECUTE_HEALTH = 4.0f;
    private static final float GIANT_SCALE = 4.0f;
    private static final double GIANT_HEIGHT = 24.0;
    private static final int GIANT_FALL_TICKS = 8;
    private static final int EXECUTION_TICKS = GIANT_FALL_TICKS + 20;
    private static final float GIANT_PORTAL_RADIUS = 3.0f;
    private static final float GIANT_PILLAR_HEIGHT = 25.0f;
    private static final float GIANT_SHOCKWAVE = 10.0f;
    private static final double GIANT_FX_RANGE = 128.0;
    private static final double FX_RANGE = 64.0;
    private static final String GLOW = "ultimatum";
    private static final DustParticleOptions BLOOD = new DustParticleOptions(new Vector3f(0.55f, 0.02f, 0.02f), 1.3f);

    private static final class Barrage {
        final LivingEntity target;
        final UltimatumBubbleEntity bubble;
        // As lanças cravadas nele (somem todas juntas no fim)
        final List<SkyLanceEntity> pinned = new ArrayList<>();
        // O dano de cada lança
        final float lanceDamage;
        int ticks;
        int lances;
        // A execução (a lança gigante): há quantos ticks começou, ou -1
        int execution = -1;

        Barrage(LivingEntity target, UltimatumBubbleEntity bubble) {
            this.target = target;
            this.bubble = bubble;
            this.lanceDamage = target instanceof Player
                    ? target.getMaxHealth() * PLAYER_TOTAL_FRACTION / LANCES
                    : LANCE_DAMAGE;
        }
    }

    // Só no servidor
    private static final Map<UUID, Barrage> BARRAGES = new HashMap<>();
    // Quem sobreviveu: até quando fica com a vida máxima menor e até quando sangra
    private static final Map<LivingEntity, Long> WOUNDED = new HashMap<>();
    private static final Map<LivingEntity, Long> BLEEDING = new HashMap<>();

    private Ultimatum() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_ultimatum")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void use(ServerPlayer player) {
        if (!Skyborn.isSkyborn(player) || !SkillClocks.freshPress(player, SkillClock.ULTIMATUM)
                || BARRAGES.containsKey(player.getUUID()) || player.isSpectator() || player.isDeadOrDying()) {
            return;
        }
        SkillClocks.clampStoredTime(player, SkybornRegistry.ULTIMATUM_COOLDOWN_END, COOLDOWN_TICKS);
        if (SkillClocks.refuseIfCooling(player, player.getData(SkybornRegistry.ULTIMATUM_COOLDOWN_END), 0, "Ultimato")) {
            return;
        }
        if (player.getHealth() >= MAX_HEALTH) {
            player.displayClientMessage(Component.literal("O Ultimato só responde abaixo de 4 corações")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        LivingEntity target = Skyborn.aimedTarget(player, RANGE);
        if (target == null) {
            player.displayClientMessage(Component.literal("Ninguém na mira").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        UltimatumBubbleEntity bubble = UltimatumBubbleEntity.around(target);
        player.level().addFreshEntity(bubble);
        Stun.apply(target, BARRAGE_TICKS + LANCE_INTERVAL, true);
        BARRAGES.put(player.getUUID(), new Barrage(target, bubble));
        player.setData(SkybornRegistry.ULTIMATUM_COOLDOWN_END, player.level().getGameTime() + COOLDOWN_TICKS);
        Skyborn.setGlow(player, GLOW, true);
        // O sino e o beacon (o julgamento) e a âncora grave por baixo
        player.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.BEACON_POWER_SELECT,
                SoundSource.PLAYERS, 2.0f, 0.5f);
        player.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.BELL_BLOCK,
                SoundSource.PLAYERS, 2.0f, 0.6f);
        player.level().playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, SoundSource.PLAYERS, 1.5f, 0.5f);
        player.displayClientMessage(Component.literal("Você ousa desafiar a ira de um DEUS?!")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        for (Map.Entry<UUID, Barrage> entry : List.copyOf(BARRAGES.entrySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            Barrage barrage = entry.getValue();
            LivingEntity target = barrage.target;
            boolean executing = barrage.execution >= 0;
            if (player == null || !player.isAlive() || target.isRemoved() || target.level() != player.level()
                    || (!target.isAlive() && !executing)) {
                finish(server, entry.getKey(), barrage);
                continue;
            }
            if (executing) {
                tickExecution(player, barrage);
                if (barrage.execution > EXECUTION_TICKS) {
                    finish(server, entry.getKey(), barrage);
                }
                continue;
            }
            if (barrage.ticks++ % LANCE_INTERVAL == 0) {
                lance(player, barrage);
            }
            if (target.isAlive() && target.getHealth() < EXECUTE_HEALTH) {
                startExecution(player, barrage);
            } else if (barrage.lances >= LANCES) {
                finish(server, entry.getKey(), barrage);
            }
        }
        tickWounds();
    }

    // Uma lança vindo de um lado qualquer e atravessando o alvo
    private static void lance(ServerPlayer player, Barrage barrage) {
        LivingEntity target = barrage.target;
        ServerLevel level = player.serverLevel();
        Vec3 center = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
        Vec3 dir = new Vec3(level.random.nextGaussian(), level.random.nextGaussian() * 0.5, level.random.nextGaussian());
        dir = dir.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : dir.normalize();
        Vec3 from = center.add(dir.scale(LANCE_DISTANCE));
        // O portal de luz abrindo de onde ela sai, e ela atravessando o alvo até ficar cravada no meio dele
        SkybornFxPayload.send(level, SkybornFxPayload.PORTAL, from, PORTAL_RADIUS, FX_RANGE);
        SkyLanceEntity lance = SkyLanceEntity.visual(player, target, from, center, LANCE_FLIGHT_TICKS);
        level.addFreshEntity(lance);
        barrage.pinned.add(lance);
        DamageSource source = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(SkybornRegistry.SKY_LANCE_DAMAGE), player);
        target.hurt(source, barrage.lanceDamage);
        level.sendParticles(BLOOD, center.x, center.y, center.z, 12, 0.25, 0.35, 0.25, 0.0);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.8f,
                1.2f + level.random.nextFloat() * 0.4f);
        barrage.lances++;
    }

    // ===== A execução: abaixo de 2 corações, a lança gigante cai do céu =====

    private static void startExecution(ServerPlayer player, Barrage barrage) {
        LivingEntity target = barrage.target;
        ServerLevel level = player.serverLevel();
        barrage.execution = 0;
        Stun.apply(target, EXECUTION_TICKS + LANCE_INTERVAL, true);
        Vec3 center = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
        Vec3 from = center.add(0.0, GIANT_HEIGHT, 0.0);
        // O portal enorme abrindo no céu, e a lança gigante caindo dele
        SkybornFxPayload.send(level, SkybornFxPayload.PORTAL, from, GIANT_PORTAL_RADIUS, GIANT_FX_RANGE);
        SkyLanceEntity giant = SkyLanceEntity.visual(player, target, from, center, GIANT_FALL_TICKS).withScale(GIANT_SCALE);
        level.addFreshEntity(giant);
        barrage.pinned.add(giant);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 3.0f, 0.5f);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS,
                3.0f, 0.4f);
        level.playSound(null, from.x, from.y, from.z, SoundEvents.TRIDENT_RIPTIDE_3.value(), SoundSource.PLAYERS,
                4.0f, 0.5f);
    }

    // A queda e, no impacto, o fim dele (sem totem nem ficar caído: de uma vez por todas)
    private static void tickExecution(ServerPlayer player, Barrage barrage) {
        if (++barrage.execution != GIANT_FALL_TICKS) {
            return;
        }
        LivingEntity target = barrage.target;
        ServerLevel level = player.serverLevel();
        Vec3 center = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
        DamageSource source = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(SkybornRegistry.SKY_LANCE_DAMAGE), player);
        if (target.isAlive()) {
            if (target instanceof ServerPlayer victim) {
                PlayerReviveCompat.killNow(victim, source);
            } else {
                target.hurt(source, Float.MAX_VALUE);
                if (target.isAlive()) {
                    target.kill();
                }
            }
        }
        level.sendParticles(BLOOD, center.x, center.y, center.z, 60, 0.6, 0.8, 0.6, 0.0);
        Skyborn.farParticles(level, SkybornRegistry.WHITE_FLAME.get(), center.x, center.y, center.z, 120, 1.5, 1.5, 1.5, 0.3);
        SkybornFxPayload.send(level, SkybornFxPayload.PILLAR, target.position(), GIANT_PILLAR_HEIGHT, GIANT_FX_RANGE);
        SkybornFxPayload.send(level, SkybornFxPayload.SHOCKWAVE, target.position(), GIANT_SHOCKWAVE, GIANT_FX_RANGE);
        SkybornFxPayload.send(level, SkybornFxPayload.LIGHT_BURST, center, 4.0f, GIANT_FX_RANGE);
        SkybornFxPayload.send(level, SkybornFxPayload.SHAKE, center, 1.0f, GIANT_FX_RANGE);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.TRIDENT_THUNDER.value(), SoundSource.PLAYERS,
                4.0f, 0.7f);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS,
                3.0f, 0.6f);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 1.5f, 0.5f);
    }

    private static void finish(MinecraftServer server, UUID caster, Barrage barrage) {
        BARRAGES.remove(caster);
        barrage.bubble.discard();
        LivingEntity target = barrage.target;
        Stun.release(target);
        ServerPlayer player = server.getPlayerList().getPlayer(caster);
        if (player != null) {
            Skyborn.setGlow(player, GLOW, false);
        }
        burst(target, barrage);
        if (!target.isAlive() || target.isRemoved()) {
            return;
        }
        long now = target.level().getGameTime();
        AttributeInstance health = target.getAttribute(Attributes.MAX_HEALTH);
        if (health != null) {
            health.addOrUpdateTransientModifier(new AttributeModifier(WOUND_ID, WOUND_HEALTH,
                    AttributeModifier.Operation.ADD_VALUE));
            if (target.getHealth() > target.getMaxHealth()) {
                target.setHealth(target.getMaxHealth());
            }
            WOUNDED.put(target, now + WOUND_TICKS);
        }
        BLEEDING.put(target, now + BLOOD_TICKS);
    }

    // O fim: as lanças se desfazem em luz e a bolha estoura num clarão branco, com a onda de choque e a tremida leve
    private static void burst(LivingEntity target, Barrage barrage) {
        if (!(target.level() instanceof ServerLevel level)) {
            return;
        }
        for (SkyLanceEntity lance : barrage.pinned) {
            if (!lance.isRemoved()) {
                level.sendParticles(ParticleTypes.END_ROD, lance.getX(), lance.getY(), lance.getZ(), 6, 0.4, 0.4, 0.4, 0.05);
                lance.discard();
            }
        }
        Vec3 center = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
        level.sendParticles(SkybornRegistry.WHITE_FLAME.get(), center.x, center.y, center.z, 60, 0.8, 0.8, 0.8, 0.2);
        SkybornFxPayload.send(level, SkybornFxPayload.LIGHT_BURST, center, 3.0f, FX_RANGE);
        SkybornFxPayload.send(level, SkybornFxPayload.SHOCKWAVE, target.position(), 6.0f, FX_RANGE);
        SkybornFxPayload.send(level, SkybornFxPayload.SHAKE, center, 0.8f, FX_RANGE);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS,
                1.2f, 1.3f);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 2.0f, 0.8f);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.PLAYERS,
                2.0f, 0.6f);
    }

    // A vida máxima volta no fim do minuto; o sangue escorre até o fim do tempo dele
    private static void tickWounds() {
        for (Map.Entry<LivingEntity, Long> entry : List.copyOf(WOUNDED.entrySet())) {
            LivingEntity entity = entry.getKey();
            if (entity.isRemoved() || !entity.isAlive() || entity.level().getGameTime() >= entry.getValue()) {
                WOUNDED.remove(entity);
                AttributeInstance health = entity.getAttribute(Attributes.MAX_HEALTH);
                if (health != null) {
                    health.removeModifier(WOUND_ID);
                }
            }
        }
        for (Map.Entry<LivingEntity, Long> entry : List.copyOf(BLEEDING.entrySet())) {
            LivingEntity entity = entry.getKey();
            if (entity.isRemoved() || !entity.isAlive() || entity.level().getGameTime() >= entry.getValue()) {
                BLEEDING.remove(entity);
            } else if (entity.tickCount % 3 == 0 && entity.level() instanceof ServerLevel level) {
                level.sendParticles(BLOOD, entity.getX(), entity.getY() + entity.getBbHeight() * 0.6, entity.getZ(),
                        2, 0.2, 0.3, 0.2, 0.0);
            }
        }
    }

    // O relógio acima da fome: as lanças em laranja e depois a recarga em cinza
    @SubscribeEvent
    public static void onClockTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean skyborn = Skyborn.isSkyborn(player);
        long now = player.level().getGameTime();
        Barrage barrage = BARRAGES.get(player.getUUID());
        long activeEnd = barrage != null ? now + Math.max(1, BARRAGE_TICKS - barrage.ticks) : 0L;
        long cooldownEnd = 0L;
        if (skyborn) {
            SkillClocks.clampStoredTime(player, SkybornRegistry.ULTIMATUM_COOLDOWN_END, COOLDOWN_TICKS);
            cooldownEnd = player.getData(SkybornRegistry.ULTIMATUM_COOLDOWN_END);
        }
        SkillClocks.sync(player, SkillClock.ULTIMATUM, skyborn, activeEnd, BARRAGE_TICKS, 0L, 0, cooldownEnd,
                COOLDOWN_TICKS - BARRAGE_TICKS);
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        Barrage barrage = BARRAGES.get(event.getEntity().getUUID());
        if (barrage != null && event.getEntity().getServer() != null) {
            finish(event.getEntity().getServer(), event.getEntity().getUUID(), barrage);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        BARRAGES.clear();
        WOUNDED.clear();
        BLEEDING.clear();
    }
}
