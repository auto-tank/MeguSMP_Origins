package com.drigohhh.drismp.skyborn;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.entity.skyborn.SunOrbEntity;
import com.drigohhh.drismp.registry.skyborn.SkybornRegistry;
import com.drigohhh.drismp.skillclock.SkillClock;
import com.drigohhh.drismp.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Amanhecer: Segundo Sol (tecla 1 da Skyborn; o poder do NeoOrigins só roda /drismp_second_sun).
// - A Skyborn sobe RISE blocos na hora e fica parada no ar (sem gravidade), com Lentidão III e os braços erguidos
//   (SkybornClient), enquanto o sol (SunOrbEntity) cresce acima da cabeça dela por CAST_TICKS.
// - No fim, o sol vai na direção da mira (o ponto olhado, até AIM_RANGE blocos) e ela desce devagar (Queda Lenta).
// - Levar mais de CANCEL_DAMAGE de dano na canalização a cancela: o sol some, ela desce devagar e a recarga é a metade.
// - Recarga de 1 minuto a partir do arremesso (30s cancelada), salva com ela. O relógio (SkillClock.SECOND_SUN) mostra a
//   canalização e depois a recarga.
@EventBusSubscriber(modid = DriSMP.MODID)
public final class SecondSun {
    private static final int CAST_TICKS = 3 * 20;
    private static final double RISE = 4.0;
    private static final double RISE_SPEED = 0.6;
    private static final int COOLDOWN_TICKS = 60 * 20;
    private static final int CANCELLED_COOLDOWN_TICKS = COOLDOWN_TICKS / 2;
    private static final float CANCEL_DAMAGE = 10.0f;
    private static final int SLOWNESS_TICKS = 10;
    private static final int SLOW_FALLING_TICKS = 5 * 20;
    private static final double AIM_RANGE = 100.0;
    private static final ResourceLocation HOVER_ID = ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "second_sun_hover");

    private static final class Cast {
        final SunOrbEntity orb;
        final double targetY;
        int ticks;
        float damage;

        Cast(SunOrbEntity orb, double targetY) {
            this.orb = orb;
            this.targetY = targetY;
        }
    }

    // Só no servidor
    private static final Map<UUID, Cast> CASTS = new HashMap<>();
    // A duração da última recarga de cada um (1 minuto ou 30s), para o anel do relógio começar cheio
    private static final Map<UUID, Integer> COOLDOWN_PHASE = new HashMap<>();

    private SecondSun() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("drismp_second_sun")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void use(ServerPlayer player) {
        if (!Skyborn.isSkyborn(player) || !SkillClocks.freshPress(player, SkillClock.SECOND_SUN)
                || CASTS.containsKey(player.getUUID()) || player.isSpectator() || player.isDeadOrDying()) {
            return;
        }
        SkillClocks.clampStoredTime(player, SkybornRegistry.SUN_COOLDOWN_END, COOLDOWN_TICKS);
        if (SkillClocks.refuseIfCooling(player, player.getData(SkybornRegistry.SUN_COOLDOWN_END), 0, "Segundo Sol")) {
            return;
        }
        SunOrbEntity orb = new SunOrbEntity(player, orbPosition(player, SunOrbEntity.MIN_RADIUS));
        player.level().addFreshEntity(orb);
        CASTS.put(player.getUUID(), new Cast(orb, player.getY() + RISE));
        setHover(player, true);
        setCasting(player, true);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE,
                SoundSource.PLAYERS, 1.5f, 1.4f);
    }

    // O centro do sol, um pouco acima da cabeça (mais alto quanto maior)
    private static Vec3 orbPosition(ServerPlayer player, float radius) {
        Vec3 eye = player.getEyePosition();
        return new Vec3(eye.x, eye.y + 0.6 + radius - 0.5, eye.z);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (CASTS.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        for (Map.Entry<UUID, Cast> entry : List.copyOf(CASTS.entrySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            Cast cast = entry.getValue();
            if (player == null) {
                cast.orb.discard();
                CASTS.remove(entry.getKey());
                continue;
            }
            if (!player.isAlive() || !Skyborn.isSkyborn(player) || cast.orb.isRemoved()
                    || player.level() != cast.orb.level()) {
                cancel(player, cast, null);
                continue;
            }
            tickCast(player, cast);
        }
    }

    private static void tickCast(ServerPlayer player, Cast cast) {
        cast.ticks++;
        // Sobe até os RISE blocos e fica parado no ar
        double missing = cast.targetY - player.getY();
        if (missing > 0.05) {
            Vec3 velocity = player.getDeltaMovement();
            player.setDeltaMovement(velocity.x, Math.min(RISE_SPEED, missing), velocity.z);
            player.hurtMarked = true;
        } else if (player.getDeltaMovement().y != 0.0) {
            Vec3 velocity = player.getDeltaMovement();
            player.setDeltaMovement(velocity.x, 0.0, velocity.z);
            player.hurtMarked = true;
        }
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SLOWNESS_TICKS, 2, false, false, true));
        float radius = Mth.lerp(Math.min(1.0f, (float) cast.ticks / CAST_TICKS), SunOrbEntity.MIN_RADIUS,
                SunOrbEntity.MAX_RADIUS);
        cast.orb.setRadius(radius);
        cast.orb.setPos(orbPosition(player, radius));
        if (cast.ticks >= CAST_TICKS) {
            launch(player, cast);
        }
    }

    private static void launch(ServerPlayer player, Cast cast) {
        Vec3 target = Skyborn.aimedPoint(player, AIM_RANGE);
        Vec3 from = cast.orb.position().add(0.0, cast.orb.getBbHeight() / 2.0, 0.0);
        Vec3 aim = target.subtract(from);
        cast.orb.launch(aim.lengthSqr() > 1.0E-4 ? aim : player.getViewVector(1.0f));
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GHAST_SHOOT,
                SoundSource.PLAYERS, 1.5f, 0.6f);
        end(player, COOLDOWN_TICKS);
    }

    // Cancelada (dano, morte, troca de dimensão, deixou de ser Skyborn): o sol some e a recarga é a metade
    private static void cancel(ServerPlayer player, Cast cast, String message) {
        cast.orb.discard();
        end(player, CANCELLED_COOLDOWN_TICKS);
        if (message != null) {
            player.displayClientMessage(Component.literal(message).withStyle(ChatFormatting.GRAY), true);
        }
    }

    private static void end(ServerPlayer player, int cooldownTicks) {
        CASTS.remove(player.getUUID());
        setHover(player, false);
        setCasting(player, false);
        player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, SLOW_FALLING_TICKS, 0, false, false, true));
        player.setData(SkybornRegistry.SUN_COOLDOWN_END, player.level().getGameTime() + cooldownTicks);
        COOLDOWN_PHASE.put(player.getUUID(), cooldownTicks);
    }

    // Parada no ar: sem gravidade enquanto canaliza
    private static void setHover(ServerPlayer player, boolean hover) {
        AttributeInstance gravity = player.getAttribute(Attributes.GRAVITY);
        if (gravity == null) {
            return;
        }
        if (hover) {
            gravity.addOrUpdateTransientModifier(new AttributeModifier(HOVER_ID, -1.0,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        } else {
            gravity.removeModifier(HOVER_ID);
        }
    }

    private static void setCasting(ServerPlayer player, boolean casting) {
        AttributeInstance instance = player.getAttribute(SkybornRegistry.SUN_CASTING);
        if (instance != null) {
            instance.setBaseValue(casting ? 1.0 : 0.0);
        }
    }

    // Mais de CANCEL_DAMAGE de dano (inclusive o que só tirou absorção) durante a canalização a cancela
    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Cast cast = CASTS.get(player.getUUID());
        if (cast == null) {
            return;
        }
        cast.damage += event.getNewDamage() + event.getReduction(DamageContainer.Reduction.ABSORPTION);
        if (cast.damage > CANCEL_DAMAGE) {
            cancel(player, cast, "O Segundo Sol se desfez");
        }
    }

    // O relógio acima da fome: a canalização em laranja e depois a recarga em cinza
    @SubscribeEvent
    public static void onClockTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean skyborn = Skyborn.isSkyborn(player);
        long now = player.level().getGameTime();
        Cast cast = CASTS.get(player.getUUID());
        long activeEnd = cast != null ? now + Math.max(1, CAST_TICKS - cast.ticks) : 0L;
        long cooldownEnd = 0L;
        if (skyborn) {
            SkillClocks.clampStoredTime(player, SkybornRegistry.SUN_COOLDOWN_END, COOLDOWN_TICKS);
            cooldownEnd = player.getData(SkybornRegistry.SUN_COOLDOWN_END);
        }
        SkillClocks.sync(player, SkillClock.SECOND_SUN, skyborn, activeEnd, CAST_TICKS, 0L, 0, cooldownEnd,
                COOLDOWN_PHASE.getOrDefault(player.getUUID(), COOLDOWN_TICKS));
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Cast cast = CASTS.get(player.getUUID());
            if (cast != null) {
                cancel(player, cast, null);
            }
            setCasting(player, false);
            COOLDOWN_PHASE.remove(player.getUUID());
        }
    }

    // A marca da canalização fica salva com o jogador: se o servidor caiu no meio, ela zera ao entrar
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            setCasting(player, false);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        CASTS.clear();
        COOLDOWN_PHASE.clear();
    }
}
