package com.drigohhh.megusmporigins.maskeman.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.maskeman.CowardMask;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.WeakHashMap;

// Máscara do Covarde, lado do cliente (que é quem move o próprio jogador): ele anda e corre por cima da água como se
// fosse chão. Parado ali por 3s, afunda normalmente, e só volta a pisar na água depois de sair dela por terra firme.
// Andando em cima dela, cada cliente toca baixinho o som de nado vanilla a cada passada e solta gotas de respingo nos
// pés (como a poeira de correr na terra), para qualquer Maskeman que estiver vendo, sem pacote nenhum.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class CowardMaskClient {
    private static final int SINK_AFTER_TICKS = 3 * 20;
    // Quanto os pés podem ter afundado (ao cair na água, por exemplo) e ainda subir de volta para a superfície
    private static final double DIP_TOLERANCE = 0.5;
    private static final double STANDING_TOLERANCE = 0.05;
    // Uma passada a cada 1,7 bloco andado, como os passos vanilla
    private static final double STEP_DISTANCE = 1.7;
    private static final double MIN_STEP_MOVEMENT = 0.01;
    private static final float STEP_VOLUME = 0.15f;
    private static final int STEP_SPLASHES = 4;

    private static int stillTicks;
    private static boolean sunk;
    // Quanto cada Maskeman à vista andou sobre a água desde a última passada
    private static final Map<Player, Double> WALKED = new WeakHashMap<>();

    private CowardMaskClient() {}

    // Antes do movimento do tick: em cima da água ele fica "no chão", e o vanilla anda, corre e pula como em terra
    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!(event.getEntity() instanceof LocalPlayer me)) {
            return;
        }
        if (sunk) {
            if (me.onGround() && !me.isInWater()) {
                sunk = false;
            }
            return;
        }
        Double surface = canWalkOnWater(me) ? waterSurface(me) : null;
        if (surface == null) {
            stillTicks = 0;
            return;
        }
        Input input = event.getInput();
        boolean moving = input.forwardImpulse != 0 || input.leftImpulse != 0 || input.jumping;
        stillTicks = moving ? 0 : stillTicks + 1;
        if (stillTicks >= SINK_AFTER_TICKS) {
            sunk = true;
            stillTicks = 0;
            return;
        }
        if (me.getY() < surface) {
            me.setPos(me.getX(), surface, me.getZ());
        }
        Vec3 motion = me.getDeltaMovement();
        if (motion.y < 0.0) {
            me.setDeltaMovement(motion.x, 0.0, motion.z);
        }
        me.setOnGround(true);
        me.resetFallDistance();
    }

    // Os passos sobre a água de todo Maskeman à vista (inclusive o próprio)
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            WALKED.clear();
            return;
        }
        for (AbstractClientPlayer player : level.players()) {
            Double surface = CowardMask.isCoward(player) ? surfaceUnderFeet(level, player) : null;
            double moved = Math.sqrt(Mth.square(player.getX() - player.xo) + Mth.square(player.getZ() - player.zo));
            if (surface == null || moved < MIN_STEP_MOVEMENT) {
                continue;
            }
            RandomSource random = player.getRandom();
            // A "poeira" dos pés: uma gota por tick andando, e algumas a mais em cada passada
            splash(level, player, surface, random, 1);
            double walked = WALKED.getOrDefault(player, 0.0) + moved;
            if (walked >= STEP_DISTANCE) {
                walked = 0.0;
                splash(level, player, surface, random, STEP_SPLASHES);
                level.playLocalSound(player.getX(), surface, player.getZ(), SoundEvents.PLAYER_SWIM, SoundSource.PLAYERS,
                        STEP_VOLUME, 1.3f + random.nextFloat() * 0.3f, false);
            }
            WALKED.put(player, walked);
        }
    }

    private static void splash(ClientLevel level, Player player, double surface, RandomSource random, int count) {
        for (int i = 0; i < count; i++) {
            level.addParticle(ParticleTypes.SPLASH, player.getX() + (random.nextDouble() - 0.5) * player.getBbWidth(),
                    surface + 0.05, player.getZ() + (random.nextDouble() - 0.5) * player.getBbWidth(), 0.0, 0.0, 0.0);
        }
    }

    // A superfície da água bem debaixo dos pés de quem está pisando nela (para qualquer jogador à vista)
    @Nullable
    private static Double surfaceUnderFeet(Level level, Player player) {
        if (player.isInWater()) {
            return null;
        }
        BlockPos pos = BlockPos.containing(player.getX(), player.getY() - 0.1, player.getZ());
        FluidState fluid = level.getFluidState(pos);
        if (!fluid.is(FluidTags.WATER) || !level.getFluidState(pos.above()).isEmpty()) {
            return null;
        }
        double surface = pos.getY() + fluid.getHeight(level, pos);
        return Math.abs(player.getY() - surface) < 0.1 ? surface : null;
    }

    private static boolean canWalkOnWater(LocalPlayer me) {
        return CowardMask.isCoward(me) && !me.getAbilities().flying && !me.isSpectator() && !me.isPassenger()
                && !me.isFallFlying();
    }

    // A altura da superfície da água logo abaixo dos pés, se ele estiver em cima dela (ou chegando nela neste tick)
    @Nullable
    private static Double waterSurface(LocalPlayer me) {
        Level level = me.level();
        BlockPos feet = BlockPos.containing(me.getX(), me.getY(), me.getZ());
        for (BlockPos pos : new BlockPos[] {feet, feet.below()}) {
            FluidState fluid = level.getFluidState(pos);
            BlockPos above = pos.above();
            if (!fluid.is(FluidTags.WATER) || !level.getFluidState(above).isEmpty()
                    || !level.getBlockState(above).getCollisionShape(level, above).isEmpty()) {
                continue;
            }
            double surface = pos.getY() + fluid.getHeight(level, pos);
            double y = me.getY();
            if ((y >= surface - DIP_TOLERANCE && y <= surface + STANDING_TOLERANCE)
                    || (y > surface && y + me.getDeltaMovement().y <= surface)) {
                return surface;
            }
        }
        return null;
    }
}
