package com.drigohhh.drismp.skyborn;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.entity.skyborn.SkyLanceEntity;
import com.drigohhh.drismp.entity.skyborn.UltimatumBubbleEntity;
import com.drigohhh.drismp.registry.skyborn.SkybornRegistry;
import com.drigohhh.drismp.skillclock.SkillClock;
import com.drigohhh.drismp.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.DustParticleOptions;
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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Amanhecer: Ultimato (tecla 4 da Skyborn, só no Evolved: o poder vem no tier 1 da origem; o poder do NeoOrigins só roda
// /drismp_ultimatum).
// - Só abaixo de MAX_HEALTH (4 corações) e com alguém na mira a até RANGE blocos (jogador ou mob, menos o time).
// - O alvo fica preso numa bolha branca (UltimatumBubbleEntity), atordoado e flutuando (Stun), e LANCES lanças brancas
//   (SkyLanceEntity, só o desenho) o atravessam, uma a cada LANCE_INTERVAL: cada uma tira LANCE_DAMAGE, atravessando
//   armadura e encantamentos e sem a invencibilidade entre um dano e outro (o tipo drismp:sky_lance), com sangue.
// - Se ele sobreviver: WOUND_HEALTH a menos de vida máxima por WOUND_TICKS, com sangue escorrendo por BLOOD_TICKS.
// - Recarga de 5 minutos a partir do uso, salva com ela. O relógio (SkillClock.ULTIMATUM) mostra as lanças e a recarga.
@EventBusSubscriber(modid = DriSMP.MODID)
public final class Ultimatum {
    private static final float MAX_HEALTH = 8.0f;
    private static final double RANGE = 10.0;
    private static final int LANCES = 20;
    private static final int LANCE_INTERVAL = 4;
    private static final int BARRAGE_TICKS = LANCES * LANCE_INTERVAL;
    private static final float LANCE_DAMAGE = 1.0f;
    private static final int LANCE_FLIGHT_TICKS = 3;
    private static final double LANCE_DISTANCE = 3.5;
    private static final double WOUND_HEALTH = -4.0;
    private static final int WOUND_TICKS = 60 * 20;
    private static final int BLOOD_TICKS = 5 * 20;
    private static final int COOLDOWN_TICKS = 5 * 60 * 20;
    private static final ResourceLocation WOUND_ID = ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "ultimatum_wound");
    private static final DustParticleOptions BLOOD = new DustParticleOptions(new Vector3f(0.55f, 0.02f, 0.02f), 1.3f);

    private static final class Barrage {
        final LivingEntity target;
        final UltimatumBubbleEntity bubble;
        int ticks;
        int lances;

        Barrage(LivingEntity target, UltimatumBubbleEntity bubble) {
            this.target = target;
            this.bubble = bubble;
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
        event.getDispatcher().register(Commands.literal("drismp_ultimatum")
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
        player.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.BEACON_POWER_SELECT,
                SoundSource.PLAYERS, 2.0f, 0.5f);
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
            if (player == null || !player.isAlive() || !target.isAlive() || target.isRemoved()
                    || target.level() != player.level()) {
                finish(entry.getKey(), barrage);
                continue;
            }
            if (barrage.ticks++ % LANCE_INTERVAL == 0) {
                lance(player, barrage);
            }
            if (barrage.lances >= LANCES) {
                finish(entry.getKey(), barrage);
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
        level.addFreshEntity(SkyLanceEntity.visual(player, from, center.subtract(dir.scale(LANCE_DISTANCE * 0.3)),
                LANCE_FLIGHT_TICKS));
        DamageSource source = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(SkybornRegistry.SKY_LANCE_DAMAGE), player);
        target.hurt(source, LANCE_DAMAGE);
        level.sendParticles(BLOOD, center.x, center.y, center.z, 12, 0.25, 0.35, 0.25, 0.0);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.8f,
                1.2f + level.random.nextFloat() * 0.4f);
        barrage.lances++;
    }

    private static void finish(UUID caster, Barrage barrage) {
        BARRAGES.remove(caster);
        barrage.bubble.discard();
        LivingEntity target = barrage.target;
        Stun.release(target);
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
        if (barrage != null) {
            finish(event.getEntity().getUUID(), barrage);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        BARRAGES.clear();
        WOUNDED.clear();
        BLEEDING.clear();
    }
}
