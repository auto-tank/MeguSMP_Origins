package com.drigohhh.megusmporigins.skyborn;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.skyborn.SunOrbEntity;
import com.drigohhh.megusmporigins.registry.skyborn.SkybornRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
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

// Amanhecer: Segundo Sol (tecla 1 da Skyborn; o poder do NeoOrigins só roda /megusmp_origins_second_sun).
// - A Skyborn sobe RISE blocos na hora e fica parada no ar (sem gravidade), com Lentidão III e os braços erguidos
//   (SkybornClient), enquanto o sol (SunOrbEntity) cresce acima da cabeça dela por CAST_TICKS.
// - No fim, o sol vai na direção da mira (o ponto olhado, até AIM_RANGE blocos). Ela continua flutuando enquanto ele voa
//   e por AFTER_EXPLOSION_TICKS depois que ele explode, e então desce devagar (Queda Lenta).
// - O som vai subindo na canalização (o sino e o beacon no começo, e a cada CHARGE_SOUND_INTERVAL a âncora carregando e
//   a ametista, cada vez mais agudos), o arremesso troa, e o impacto é pesado (SunOrbEntity). As asas brilham em
//   dourado do começo até ela descer (Skyborn.setGlow).
// - Levar mais de CANCEL_DAMAGE de dano na canalização a cancela: o sol some, ela desce devagar e a recarga é a metade.
// - Recarga de 42s a partir do arremesso (21s cancelada), salva com ela. O relógio (SkillClock.SECOND_SUN) mostra a
//   canalização e depois a recarga.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class SecondSun {
    private static final int CAST_TICKS = 3 * 20;
    private static final double RISE = 4.0;
    private static final double RISE_SPEED = 0.6;
    private static final int COOLDOWN_TICKS = 42 * 20;
    private static final int CANCELLED_COOLDOWN_TICKS = COOLDOWN_TICKS / 2;
    private static final float CANCEL_DAMAGE = 10.0f;
    private static final int SLOWNESS_TICKS = 10;
    private static final int SLOW_FALLING_TICKS = 5 * 20;
    private static final double AIM_RANGE = 100.0;
    private static final ResourceLocation HOVER_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "second_sun_hover");
    private static final int AFTER_EXPLOSION_TICKS = 30;
    private static final int CHARGE_SOUND_INTERVAL = 10;
    private static final String GLOW = "second_sun";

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

    // Depois do arremesso, flutuando: o sol voando e, quando ele explodir, até quando ela fica no ar
    private static final class Afterglow {
        final SunOrbEntity orb;
        long releaseAt;

        Afterglow(SunOrbEntity orb) {
            this.orb = orb;
        }
    }

    // Só no servidor
    private static final Map<UUID, Cast> CASTS = new HashMap<>();
    private static final Map<UUID, Afterglow> HOVERING = new HashMap<>();
    // A duração da última recarga de cada um (42s ou 21s), para o anel do relógio começar cheio
    private static final Map<UUID, Integer> COOLDOWN_PHASE = new HashMap<>();

    private SecondSun() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_second_sun")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void use(ServerPlayer player) {
        if (!Skyborn.isSkyborn(player) || !SkillClocks.freshPress(player, SkillClock.SECOND_SUN)
                || CASTS.containsKey(player.getUUID()) || HOVERING.containsKey(player.getUUID())
                || player.isSpectator() || player.isDeadOrDying()) {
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
        Skyborn.setGlow(player, GLOW, true);
        sound(player, SoundEvents.BEACON_ACTIVATE, 1.5f, 1.4f);
        sound(player, SoundEvents.BELL_BLOCK, 1.2f, 1.5f);
    }

    private static void sound(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
    }

    // A posição da entidade do sol (os pés dela): o centro acima da cabeça (SunOrbEntity.aboveHead), meio bloco abaixo
    private static Vec3 orbPosition(ServerPlayer player, float radius) {
        return SunOrbEntity.aboveHead(player.getEyePosition(), radius).subtract(0.0, 0.5, 0.0);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (CASTS.isEmpty() && HOVERING.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        tickHovering(server);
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
        // A carga subindo de tom até o arremesso
        if (cast.ticks % CHARGE_SOUND_INTERVAL == 0) {
            float progress = (float) cast.ticks / CAST_TICKS;
            sound(player, SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.0f, 0.6f + progress);
            sound(player, SoundEvents.AMETHYST_BLOCK_CHIME, 1.5f, 0.7f + progress * 1.1f);
        }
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
        sound(player, SoundEvents.GHAST_SHOOT, 1.5f, 0.6f);
        sound(player, SoundEvents.BLAZE_SHOOT, 1.2f, 0.7f);
        sound(player, SoundEvents.BELL_RESONATE, 1.0f, 1.4f);
        // A recarga já começa; ela continua no ar até o sol explodir (e mais um pouco)
        CASTS.remove(player.getUUID());
        setCasting(player, false);
        startCooldown(player, COOLDOWN_TICKS);
        HOVERING.put(player.getUUID(), new Afterglow(cast.orb));
    }

    private static void tickHovering(MinecraftServer server) {
        for (Map.Entry<UUID, Afterglow> entry : List.copyOf(HOVERING.entrySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            Afterglow afterglow = entry.getValue();
            if (player == null) {
                HOVERING.remove(entry.getKey());
                continue;
            }
            long now = player.level().getGameTime();
            if (afterglow.releaseAt == 0L && afterglow.orb.isRemoved()) {
                afterglow.releaseAt = now + AFTER_EXPLOSION_TICKS;
            }
            if (!player.isAlive() || !Skyborn.isSkyborn(player)
                    || (afterglow.releaseAt != 0L && now >= afterglow.releaseAt)) {
                release(player);
            } else if (player.getDeltaMovement().y != 0.0) {
                Vec3 velocity = player.getDeltaMovement();
                player.setDeltaMovement(velocity.x, 0.0, velocity.z);
                player.hurtMarked = true;
            }
        }
    }

    // Desce devagar
    private static void release(ServerPlayer player) {
        HOVERING.remove(player.getUUID());
        setHover(player, false);
        Skyborn.setGlow(player, GLOW, false);
        player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, SLOW_FALLING_TICKS, 0, false, false, true));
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
        setCasting(player, false);
        startCooldown(player, cooldownTicks);
        release(player);
    }

    private static void startCooldown(ServerPlayer player, int cooldownTicks) {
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
            HOVERING.remove(player.getUUID());
            setHover(player, false);
            setCasting(player, false);
            Skyborn.clearGlow(player);
            COOLDOWN_PHASE.remove(player.getUUID());
        }
    }

    // A marca da canalização fica salva com o jogador: se o servidor caiu no meio, ela zera ao entrar
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            setCasting(player, false);
            Skyborn.clearGlow(player);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        CASTS.clear();
        HOVERING.clear();
        COOLDOWN_PHASE.clear();
    }
}
