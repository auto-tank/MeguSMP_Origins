package com.drigohhh.drismp.bruxa;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.entity.bruxa.BroomEntity;
import com.drigohhh.drismp.registry.bruxa.BruxaRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;

// Locomotiva Espectral (skill 1 da Bruxa Coração; o poder do NeoOrigins só roda /drismp_broom): tira a vassoura e já
// monta nela; apertando de novo, guarda a vassoura. O voo em si fica na BroomEntity.
// - Guardando no ar, a bruxa ganha alguns segundos de Queda Lenta para não se espatifar.
// - A tecla de agachar desce em vez de desmontar: só a skill tira a bruxa da vassoura.
@EventBusSubscriber(modid = DriSMP.MODID)
public final class SpectralBroom {
    private static final int SLOW_FALL_TICKS = 5 * 20;

    private SpectralBroom() {}

    // Chamado pelo poder no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("drismp_broom")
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
        if (player.isPassenger()) {
            player.displayClientMessage(Component.literal("Desça daí antes de chamar a vassoura."), true);
            return;
        }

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
}
