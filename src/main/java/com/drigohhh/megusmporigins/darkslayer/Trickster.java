package com.drigohhh.megusmporigins.darkslayer;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.network.TrickInputPayload;
import com.drigohhh.megusmporigins.registry.darkslayer.DarkSlayerRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Truque de Esquiva (o poder do NeoOrigins só roda /megusmp_origins_trickster): um teleporte de 3 blocos na direção em que o
// Dark Slayer está andando (as teclas de movimento, que o cliente manda pelo TrickInputPayload: frente, trás, os lados
// e as diagonais), no chão ou no meio do pulo. Parado (ou só pulando), 3 blocos para cima. Não precisa da Yamato.
// - Para no que estiver no caminho (paredes, teto), subindo degraus de até 1 bloco no caminho; sem espaço nenhum, não
//   gasta a recarga;
// - de lado, ele mantém o embalo (no meio do pulo, o pulo continua); para cima, ele fica parado no ar no topo e cai;
// - fica uma imagem residual azul onde ele estava. Recarga: 2s.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Trickster {
    public static final int COOLDOWN_TICKS = 2 * 20;
    public static final double DISTANCE = 3.0;
    private static final double STEP = 0.25;
    private static final double MIN_MOVE = 0.4;

    // As teclas de movimento de cada Dark Slayer (só no servidor)
    private static final Map<UUID, Byte> INPUT = new HashMap<>();

    private Trickster() {}

    public static void setInput(ServerPlayer player, byte keys) {
        INPUT.put(player.getUUID(), keys);
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_trickster")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    press(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void press(ServerPlayer player) {
        if (!DarkSlayer.isDarkSlayer(player) || !SkillClocks.freshPress(player, SkillClock.TRICKSTER)
                || player.isSpectator() || !player.isAlive()) {
            return;
        }
        if (SkillClocks.refuseIfCooling(player, player.getData(DarkSlayerRegistry.TRICK_USED), COOLDOWN_TICKS,
                "Truque de Esquiva")) {
            return;
        }
        if (player.isPassenger()) {
            player.stopRiding();
        }
        Vec3 direction = direction(player, INPUT.getOrDefault(player.getUUID(), (byte) 0));
        boolean up = direction == null;
        Vec3 move = up ? climb(player) : dash(player, direction);
        if (move.length() < MIN_MOVE) {
            player.displayClientMessage(Component.translatable("message.megusmp_origins.trickster.no_room")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        player.setData(DarkSlayerRegistry.TRICK_USED, player.level().getGameTime());

        ServerLevel level = player.serverLevel();
        Vec3 from = player.position();
        Vec3 to = from.add(move);
        DarkSlayer.afterimage(player, from);
        burst(level, from, player.getBbHeight());
        if (up) {
            // Para cima: X e Z relativos (o embalo de lado continua) e o Y absoluto, que zera a velocidade vertical
            player.connection.teleport(to.x, to.y, to.z, player.getYRot(), player.getXRot(),
                    EnumSet.of(RelativeMovement.X, RelativeMovement.Z, RelativeMovement.Y_ROT, RelativeMovement.X_ROT));
        } else {
            // De lado: tudo relativo, o jogador mantém a velocidade (e o pulo) e a câmera não mexe
            player.connection.teleport(to.x, to.y, to.z, player.getYRot(), player.getXRot(), EnumSet.allOf(RelativeMovement.class));
        }
        burst(level, to, player.getBbHeight());
        DarkSlayer.sound(level, from, SoundEvents.ILLUSIONER_MIRROR_MOVE, 0.9f, 1.3f);
        DarkSlayer.sound(level, to, SoundEvents.ENDERMAN_TELEPORT, 0.35f, 1.7f);
        DarkSlayer.sound(level, to, SoundEvents.AMETHYST_BLOCK_CHIME, 0.8f, 1.5f);
    }

    // A direção das teclas de movimento no chão (null = nenhuma: vai para cima). Frente e trás juntas se anulam, como
    // no movimento normal.
    @Nullable
    private static Vec3 direction(ServerPlayer player, byte keys) {
        double forward = ((keys & TrickInputPayload.FORWARD) != 0 ? 1 : 0) - ((keys & TrickInputPayload.BACK) != 0 ? 1 : 0);
        double left = ((keys & TrickInputPayload.LEFT) != 0 ? 1 : 0) - ((keys & TrickInputPayload.RIGHT) != 0 ? 1 : 0);
        if (forward == 0 && left == 0) {
            return null;
        }
        // O mesmo cálculo do vanilla (Entity.getInputVector) com a yaw de quem olha
        double yaw = Math.toRadians(player.getYRot());
        double sin = Math.sin(yaw);
        double cos = Math.cos(yaw);
        return new Vec3(left * cos - forward * sin, 0.0, forward * cos + left * sin).normalize();
    }

    // Anda em passos pequenos até onde couber; um degrau de até 1 bloco no caminho é subido
    private static Vec3 dash(ServerPlayer player, Vec3 direction) {
        AABB box = player.getBoundingBox();
        int steps = (int) Math.ceil(DISTANCE / STEP);
        Vec3 step = direction.scale(DISTANCE / steps);
        Vec3 done = Vec3.ZERO;
        for (int i = 0; i < steps; i++) {
            Vec3 next = done.add(step);
            if (fits(player, box.move(next))) {
                done = next;
                continue;
            }
            Vec3 lifted = null;
            for (double lift : new double[]{0.6, 1.0}) {
                Vec3 candidate = next.add(0.0, lift, 0.0);
                if (fits(player, box.move(done.add(0.0, lift, 0.0))) && fits(player, box.move(candidate))) {
                    lifted = candidate;
                    break;
                }
            }
            if (lifted == null) {
                break;
            }
            done = lifted;
        }
        return done;
    }

    private static Vec3 climb(ServerPlayer player) {
        AABB box = player.getBoundingBox();
        int steps = (int) Math.ceil(DISTANCE / STEP);
        Vec3 step = new Vec3(0.0, DISTANCE / steps, 0.0);
        Vec3 done = Vec3.ZERO;
        for (int i = 0; i < steps; i++) {
            Vec3 next = done.add(step);
            if (!fits(player, box.move(next))) {
                break;
            }
            done = next;
        }
        return done;
    }

    // Cabe sem entrar em bloco, sem passar da borda do mundo e sem cair dentro de lava
    private static boolean fits(ServerPlayer player, AABB box) {
        return player.level().noCollision(player, box) && player.level().getBlockStatesIfLoaded(box)
                .noneMatch(state -> state.getFluidState().is(FluidTags.LAVA));
    }

    // O lampejo azul de quem some e de quem aparece
    private static void burst(ServerLevel level, Vec3 feet, float height) {
        double y = feet.y + height * 0.5;
        level.sendParticles(DarkSlayer.CYAN_DUST, feet.x, y, feet.z, 16, 0.3, height * 0.35, 0.3, 0.0);
        level.sendParticles(DarkSlayer.DEEP_BLUE_DUST, feet.x, y, feet.z, 8, 0.35, height * 0.4, 0.35, 0.0);
        level.sendParticles(ParticleTypes.END_ROD, feet.x, y, feet.z, 6, 0.25, height * 0.3, 0.25, 0.03);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, feet.x, y, feet.z, 5, 0.3, height * 0.3, 0.3, 0.1);
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        INPUT.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        INPUT.clear();
    }
}
