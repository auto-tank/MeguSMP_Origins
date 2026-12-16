package com.drigohhh.megusmporigins.bruxa;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.bruxa.BroomEntity;
import com.drigohhh.megusmporigins.registry.bruxa.BruxaRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

// Locomotiva Espectral (skill 1 da Bruxa Coração; o poder do NeoOrigins só roda /megusmp_origins_broom): canaliza por 1s e então
// tira a vassoura e já monta nela; apertando de novo, guarda a vassoura. O voo em si fica na BroomEntity.
// - A canalização é interrompida se a bruxa for atingida (ver isHit), morrer, montar em outra coisa ou trocar de mundo.
// - Guardando no ar, a bruxa ganha alguns segundos de Queda Lenta para não se espatifar.
// - Atingida no ar em cima da vassoura, ela cai na hora (sem Queda Lenta) e a skill fica 10s em recarga.
// - A tecla de agachar desce em vez de desmontar: só a skill tira a bruxa da vassoura.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class SpectralBroom {
    private static final int SLOW_FALL_TICKS = 5 * 20;
    private static final int CHANNEL_TICKS = 20;
    private static final int KNOCKED_OFF_COOLDOWN_TICKS = 10 * 20;
    // Folga abaixo da caixa da vassoura para ela contar como pousada
    private static final double GROUND_CHECK = 0.2;

    // Quem está canalizando → tick do servidor em que começou
    private static final Map<UUID, Integer> CHANNELING = new HashMap<>();
    // Quem foi derrubada → tick do servidor em que pode usar a skill de novo
    private static final Map<UUID, Integer> COOLDOWN_ENDS = new HashMap<>();

    private SpectralBroom() {}

    // Chamado pelo poder no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_broom")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    press(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void press(ServerPlayer player) {
        if (!BruxaCoracao.isWitch(player) || player.isSpectator() || player.isDeadOrDying() || player.isSleeping()) {
            return;
        }
        if (player.getVehicle() instanceof BroomEntity broom) {
            stow(player, broom);
            return;
        }
        if (CHANNELING.containsKey(player.getUUID())) {
            return;
        }
        int remaining = remainingCooldown(player);
        if (remaining > 0) {
            player.displayClientMessage(Component.literal("Sua vassoura ainda está se recompondo ("
                    + (remaining + 19) / 20 + "s)").withStyle(ChatFormatting.RED), true);
            return;
        }
        if (player.isPassenger()) {
            player.displayClientMessage(Component.literal("Desça daí antes de chamar a vassoura."), true);
            return;
        }

        CHANNELING.put(player.getUUID(), player.server.getTickCount());
        player.level().playSound(null, player.getX(), player.getY() + 1.0, player.getZ(),
                SoundEvents.EVOKER_PREPARE_SUMMON, SoundSource.PLAYERS, 0.6f, 1.6f);
        player.displayClientMessage(Component.literal("Chamando a vassoura...").withStyle(ChatFormatting.AQUA), true);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (CHANNELING.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        int now = server.getTickCount();
        Iterator<Map.Entry<UUID, Integer>> it = CHANNELING.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Integer> entry = it.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || !canChannel(player)) {
                it.remove();
                continue;
            }
            int elapsed = now - entry.getValue();
            if (elapsed >= CHANNEL_TICKS) {
                it.remove();
                summon(player);
            } else {
                channelParticles(player, elapsed);
            }
        }
    }

    private static boolean canChannel(ServerPlayer player) {
        return BruxaCoracao.isWitch(player) && player.isAlive() && !player.isRemoved() && !player.isSpectator()
                && !player.isSleeping() && !player.isPassenger();
    }

    // Faíscas de bruxa subindo em volta dela, cada vez mais rápido
    private static void channelParticles(ServerPlayer player, int elapsed) {
        ServerLevel level = player.serverLevel();
        double angle = elapsed * 0.6;
        for (int i = 0; i < 2; i++) {
            double a = angle + Math.PI * i;
            level.sendParticles(ParticleTypes.WITCH, player.getX() + Math.cos(a) * 0.8,
                    player.getY() + 0.2 + elapsed * 0.08, player.getZ() + Math.sin(a) * 0.8, 1, 0.0, 0.0, 0.0, 0.0);
        }
        if (elapsed % 4 == 0) {
            level.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 0.8, player.getZ(),
                    2, 0.4, 0.4, 0.4, 0.01);
        }
    }

    private static void summon(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BroomEntity broom = BruxaRegistry.BROOM.get().create(level);
        if (broom == null) {
            return;
        }
        broom.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0.0f);
        // Já no ar (pulando ou de elytra), a vassoura começa com o embalo dela
        broom.setDeltaMovement(player.getDeltaMovement());
        if (!level.addFreshEntity(broom)) {
            return;
        }
        if (player.isFallFlying()) {
            player.stopFallFlying();
        }
        if (!player.startRiding(broom, true)) {
            broom.discard();
            return;
        }
        player.resetFallDistance();

        double stickY = broom.getY() + BroomEntity.STICK_HEIGHT;
        level.sendParticles(ParticleTypes.END_ROD, broom.getX(), stickY, broom.getZ(), 12, 0.6, 0.2, 0.6, 0.02);
        level.sendParticles(ParticleTypes.GLOW, broom.getX(), stickY, broom.getZ(), 6, 0.6, 0.2, 0.6, 0.0);
        level.playSound(null, broom.getX(), stickY, broom.getZ(), SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.7f, 1.5f);
        level.playSound(null, broom.getX(), stickY, broom.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.2f, 1.0f);
        // Vem depois do "Aperte Shift para desmontar" do vanilla e toma o lugar dele na barra de ação
        player.displayClientMessage(Component.literal("Pular sobe, agachar desce. Use a skill de novo para descer da vassoura.")
                .withStyle(ChatFormatting.AQUA), true);
    }

    private static void stow(ServerPlayer player, BroomEntity broom) {
        boolean inAir = !broom.onGround();
        broom.release();
        player.stopRiding();
        broom.vanish();
        player.resetFallDistance();
        if (inAir) {
            player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, SLOW_FALL_TICKS, 0, false, false, true));
        }
    }

    private static void knockOff(ServerPlayer player, BroomEntity broom) {
        broom.release();
        player.stopRiding();
        broom.vanish();
        COOLDOWN_ENDS.put(player.getUUID(), player.server.getTickCount() + KNOCKED_OFF_COOLDOWN_TICKS);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.SHIELD_BREAK, SoundSource.PLAYERS, 0.8f, 1.2f);
        player.displayClientMessage(Component.literal("Você foi derrubada da vassoura! (10s)")
                .withStyle(ChatFormatting.RED), true);
    }

    private static int remainingCooldown(ServerPlayer player) {
        Integer end = COOLDOWN_ENDS.get(player.getUUID());
        if (end == null) {
            return 0;
        }
        int remaining = end - player.server.getTickCount();
        if (remaining <= 0) {
            COOLDOWN_ENDS.remove(player.getUUID());
            return 0;
        }
        return remaining;
    }

    // "Atingida": dano que veio de alguém ou de alguma coisa (golpe, flecha, poção arremessada, explosão...) e que tirou
    // vida ou corações de absorção. Fogo, veneno, wither, sufocar etc. não contam.
    private static boolean isHit(LivingDamageEvent.Post event) {
        DamageSource source = event.getSource();
        return (source.getEntity() != null || source.getDirectEntity() != null)
                && (event.getNewDamage() > 0 || event.getReduction(DamageContainer.Reduction.ABSORPTION) > 0);
    }

    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !isHit(event)) {
            return;
        }
        if (CHANNELING.remove(player.getUUID()) != null) {
            player.displayClientMessage(Component.literal("A invocação da vassoura foi interrompida.")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        if (player.getVehicle() instanceof BroomEntity broom && !broom.isReleased() && isAirborne(broom)) {
            knockOff(player, broom);
        }
    }

    // A caixa da vassoura (que cobre a bruxa sentada) não encosta em nada logo abaixo dela
    private static boolean isAirborne(BroomEntity broom) {
        return broom.level().noCollision(broom, broom.getBoundingBox().move(0.0, -GROUND_CHECK, 0.0));
    }

    // O vanilla desmonta quem aperta a tecla de agachar (Player.rideTick); na vassoura ela é para descer, e só a skill
    // tira a bruxa da vassoura, no ar ou no chão. Morrer, teleportar, trocar de dimensão e a vassoura sumir continuam
    // desmontando.
    @SubscribeEvent
    public static void onDismount(EntityMountEvent event) {
        if (event.isDismounting() && !event.getLevel().isClientSide()
                && event.getEntityBeingMounted() instanceof BroomEntity broom
                && event.getEntityMounting() instanceof ServerPlayer player
                && player.isShiftKeyDown() && player.isAlive() && !player.isRemoved()
                && !broom.isRemoved() && !broom.isReleased()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        CHANNELING.remove(event.getEntity().getUUID());
    }

    // O relógio acima da fome: só os 10s de recarga de quando ela é derrubada da vassoura (a recarga conta pelos ticks
    // do servidor, que andam junto com o relógio do mundo; o fim é passado para o relógio do mundo)
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            SkillClocks.sync(player, SkillClock.BROOM, BruxaCoracao.isWitch(player), 0L, 0, 0L, 0,
                    player.level().getGameTime() + remainingCooldown(player), KNOCKED_OFF_COOLDOWN_TICKS);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        CHANNELING.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        CHANNELING.clear();
        COOLDOWN_ENDS.clear();
    }
}
