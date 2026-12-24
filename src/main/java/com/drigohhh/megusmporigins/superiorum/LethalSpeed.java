package com.drigohhh.megusmporigins.superiorum;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.superiorum.SuperiorUmRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.EnumSet;

// Velocidade Mortal (tecla 2 do Superior Um; o poder do NeoOrigins só roda /megusmp_origins_lethal_speed). Só à noite.
// Um teleporte de até DISTANCE blocos para onde ela olha (também para cima e para baixo), como o Blood Step, no chão ou no
// ar: chega no bloco que ela está mirando (de pé em cima dele, se for o chão) ou, sem bloco no caminho, vai à distância
// máxima (ver destination). Não entra em bloco, em lava nem passa da borda do mundo. Não deixa rastro nenhum: só o som de uma rajada de vento curta. Depois, Velocidade III e Pressa II por 10s.
// A câmera não mexe, o teleporte para a queda (ela cai de onde chegou, sem o dano acumulado). Sem espaço para andar
// pelo menos MIN_MOVE, não gasta a recarga. Recarga: COOLDOWN_TICKS (12s).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class LethalSpeed {
    public static final int COOLDOWN_TICKS = 12 * 20;
    private static final double DISTANCE = 10.0;
    private static final double STEP = 0.25;
    private static final double MIN_MOVE = 1.0;
    private static final double LIFT = 1.5;
    private static final int BUFF_TICKS = 10 * 20;
    static final String NAME = "Velocidade Mortal";

    private LethalSpeed() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_lethal_speed")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void use(ServerPlayer player) {
        if (!SuperiorUm.isSuperiorUm(player) || !SkillClocks.freshPress(player, SkillClock.LETHAL_SPEED)
                || !SuperiorUm.canAct(player)) {
            return;
        }
        SkillClocks.clampStoredTime(player, SuperiorUmRegistry.LETHAL_SPEED_USED, 0L);
        if (SkillClocks.refuseIfCooling(player, player.getData(SuperiorUmRegistry.LETHAL_SPEED_USED), COOLDOWN_TICKS, NAME)
                || SuperiorUm.refuseUnlessNight(player, NAME)) {
            return;
        }
        if (player.isPassenger()) {
            player.stopRiding();
        }
        Vec3 move = destination(player).subtract(player.position());
        if (move.length() < MIN_MOVE) {
            player.displayClientMessage(Component.translatable("message.megusmp_origins.lethal_speed.no_room")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        ServerLevel level = player.serverLevel();
        Vec3 from = player.position();
        Vec3 to = from.add(move);
        player.setData(SuperiorUmRegistry.LETHAL_SPEED_USED, level.getGameTime());
        // A posição absoluta (o embalo para) e a rotação relativa (a câmera não mexe)
        player.connection.teleport(to.x, to.y, to.z, player.getYRot(), player.getXRot(),
                EnumSet.of(RelativeMovement.Y_ROT, RelativeMovement.X_ROT));
        player.resetFallDistance();
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, BUFF_TICKS, 2, false, true, true));
        player.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, BUFF_TICKS, 1, false, true, true));
        // Só o vento: nada de partículas nem rastro
        SuperiorUm.sound(level, from, SoundEvents.BREEZE_SHOOT, 0.7f, 1.7f);
        SuperiorUm.sound(level, to, SoundEvents.WIND_CHARGE_THROW, 0.6f, 1.4f);
    }

    // Para onde ela vai (os pés): um raio dos olhos na direção da mira, até DISTANCE blocos.
    // - Mirando num bloco: chega nele. No chão (a face de cima), de pé em cima dele; numa parede, encostada nela; num teto,
    //   logo abaixo dele.
    // - Sem bloco no caminho: vai até a distância máxima, com os olhos na linha da mira.
    // Se o ponto não couber (um degrau, um declive, lava), sobe até LIFT procurando espaço e, se nem assim couber, volta pela
    // linha até onde couber. Funciona no chão e no ar (o raio não começa nos pés, então o chão debaixo dela não atrapalha).
    private static Vec3 destination(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0f).normalize();
        double eyeHeight = player.getEyeHeight();
        double halfWidth = player.getBbWidth() / 2.0;
        BlockHitResult hit = player.level().clip(new ClipContext(eye, eye.add(look.scale(DISTANCE)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 target;
        if (hit.getType() == HitResult.Type.MISS) {
            target = eye.add(look.scale(DISTANCE)).subtract(0.0, eyeHeight, 0.0);
        } else {
            Vec3 at = hit.getLocation();
            Direction face = hit.getDirection();
            if (face == Direction.UP) {
                target = at;
            } else if (face == Direction.DOWN) {
                target = at.subtract(0.0, player.getBbHeight() + 0.01, 0.0);
            } else {
                target = at.add(face.getStepX() * (halfWidth + 0.01), -eyeHeight, face.getStepZ() * (halfWidth + 0.01));
            }
        }
        Vec3 from = player.position();
        Vec3 line = target.subtract(from);
        int steps = Math.max(1, (int) Math.ceil(line.length() / STEP));
        // Do ponto escolhido de volta até ela: o primeiro lugar que couber (subindo um pouco, se precisar)
        for (int i = steps; i > 0; i--) {
            Vec3 feet = from.add(line.scale((double) i / steps));
            Vec3 spot = lift(player, feet);
            if (spot != null) {
                return spot;
            }
        }
        return from;
    }

    // O ponto, ou o primeiro acima dele (até LIFT blocos) em que ela cabe
    private static Vec3 lift(ServerPlayer player, Vec3 feet) {
        AABB box = player.getBoundingBox().move(feet.subtract(player.position()));
        for (double up = 0.0; up <= LIFT; up += STEP) {
            if (fits(player, box.move(0.0, up, 0.0))) {
                return feet.add(0.0, up, 0.0);
            }
        }
        return null;
    }

    // Cabe sem entrar em bloco, sem passar da borda do mundo e sem cair dentro de lava
    private static boolean fits(ServerPlayer player, AABB box) {
        return player.level().noCollision(player, box) && player.level().getBlockStatesIfLoaded(box)
                .noneMatch(state -> state.getFluidState().is(FluidTags.LAVA));
    }
}
