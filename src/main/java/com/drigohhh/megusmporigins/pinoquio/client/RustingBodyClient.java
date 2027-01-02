package com.drigohhh.megusmporigins.pinoquio.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.pinoquio.ClockworkBody;
import com.drigohhh.megusmporigins.pinoquio.PainBar;
import com.drigohhh.megusmporigins.pinoquio.RustingBody;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// Minha boneca de lata bateu o nariz no chão, o peso do metal (no cliente, que é quem move o próprio jogador): na água
// e na lava o Pinóquio afunda como uma pérola do Ender, com a gravidade inteira (só a água ou a lava freiam a queda), e
// não nada: o espaço não o faz subir e ele não entra no nado de corrida. No fundo o espaço dá um pulo lento, como se a
// gravidade fosse outra, que chega a pouco mais de 1 bloco: dá para subir degraus e sair pela borda. Na água rasa o pulo
// é o comum, e as colunas de bolhas ainda o levam. Na forma de coração ele não é de metal: nada como qualquer um.
// No Evoluído ele é só um pouco pesado: parado afunda devagar, nada para cima com metade da força e não entra no nado de
// corrida, mas sai de qualquer água ou lava.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class RustingBodyClient {
    // O pulo do fundo: sobe por 1s até ~1,26 bloco e desce no mesmo ritmo
    private static final double HOP_SPEED = 0.12;
    private static final double HOP_GRAVITY = 0.006;
    // Quanto a água freia o movimento de lado (LivingEntity.travel), andando e correndo
    private static final float WATER_DRAG = 0.8F;
    private static final float SPRINT_WATER_DRAG = 0.9F;
    private static final float EFFICIENT_WATER_DRAG = 0.54600006F;

    // Evoluído: parte do impulso vanilla para cima (0,04 por tick) é desfeita, e quem está parado afunda um pouco mais.
    // Na água sai metade do impulso. A lava corta metade da velocidade a cada tick e puxa 0,02 para baixo, o que já
    // come metade do impulso: tirar mais 0,02 zerava a subida (ele boiava no lugar sem conseguir sair). Lá sai só 0,01,
    // e ele sobe na metade da velocidade vanilla (0,02 por tick em vez de 0,04).
    private static final double HEAVY_SWIM_DAMPING = 0.02;
    private static final double HEAVY_LAVA_SWIM_DAMPING = 0.01;
    private static final double HEAVY_SINK = 0.008;

    // Ticks desde o começo do pulo do fundo (-1: sem pulo)
    private static int hopTicks = -1;

    private RustingBodyClient() {}

    // LOW: depois de ClockworkBodyClient, que trava os comandos da estátua (com o espaço que a vira coração passando: o
    // servidor percebe o pulo do fundo como percebe o comum)
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!(event.getEntity() instanceof LocalPlayer me)) {
            return;
        }
        if (swimsHeavy(me)) {
            hopTicks = -1;
            heavySwim(me, event.getInput());
            return;
        }
        if (!sinks(me)) {
            hopTicks = -1;
            return;
        }
        Input input = event.getInput();
        if (me.onGround() && me.getFluidTypeHeight(me.getMaxHeightFluidType()) <= me.getFluidJumpThreshold()) {
            hopTicks = -1;
            return;
        }
        boolean jump = input.jumping;
        // Sem nadar para cima
        input.jumping = false;

        // O pulo acaba ao pousar, ao bater a cabeça ou quando a descida chega à velocidade da subida
        if (hopTicks > 0 && (me.onGround() || me.verticalCollision)) {
            hopTicks = -1;
        }
        if (hopTicks < 0 && jump && me.onGround()) {
            hopTicks = 0;
        }
        if (hopTicks >= 0) {
            double speed = HOP_SPEED - HOP_GRAVITY * hopTicks++;
            if (speed >= -HOP_SPEED) {
                Vec3 motion = me.getDeltaMovement();
                me.setDeltaMovement(motion.x, speed, motion.z);
                return;
            }
            hopTicks = -1;
        }

        if (me.onGround() || (me.hasEffect(MobEffects.SLOW_FALLING) && me.getDeltaMovement().y <= 0.0)
                || me.level().getBlockState(me.blockPosition()).is(Blocks.BUBBLE_COLUMN)) {
            return;
        }
        // O vanilla só puxa para baixo 1/16 da gravidade na água e 1/4 na lava: o resto vem aqui
        double gravity = me.getGravity();
        double fluidGravity = me.isInWater() ? gravity / 16.0 : gravity / 4.0;
        me.setDeltaMovement(me.getDeltaMovement().add(0.0, fluidGravity - gravity, 0.0));
    }

    // Sem o nado de corrida: a corrida é desligada antes de o cliente mandar a posição, então nem o servidor nem o
    // próximo tick o veem correndo. O vanilla liga a corrida de novo antes do movimento de cada tick, e quem corre na
    // água é menos freado: essa diferença é desfeita.
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof LocalPlayer me) || (!sinks(me) && !swimsHeavy(me))) {
            return;
        }
        if (me.isSprinting()) {
            if (me.isInWater() && !me.hasEffect(MobEffects.DOLPHINS_GRACE)) {
                double slowdown = waterDrag(me, WATER_DRAG) / waterDrag(me, SPRINT_WATER_DRAG);
                Vec3 motion = me.getDeltaMovement();
                me.setDeltaMovement(motion.x * slowdown, motion.y, motion.z * slowdown);
            }
            me.setSprinting(false);
        }
        me.setSwimming(false);
    }

    // O Evoluído na água ou na lava (o vanilla soma 0,04 por tick para cima a quem segura o pulo: parte é desfeita)
    private static void heavySwim(LocalPlayer me, Input input) {
        if (me.onGround() || me.level().getBlockState(me.blockPosition()).is(Blocks.BUBBLE_COLUMN)) {
            return;
        }
        double damping = me.isInWater() ? HEAVY_SWIM_DAMPING : HEAVY_LAVA_SWIM_DAMPING;
        double extra = input.jumping ? -damping : -HEAVY_SINK;
        me.setDeltaMovement(me.getDeltaMovement().add(0.0, extra, 0.0));
    }

    private static boolean swimsHeavy(LocalPlayer me) {
        return (me.isInWater() || me.isInLava()) && RustingBody.hasRustingBody(me) && PainBar.isEvolved(me)
                && !ClockworkBody.isHeartForm(me) && !me.getAbilities().flying && !me.isPassenger() && !me.isSpectator()
                && !me.isFallFlying();
    }

    private static boolean sinks(LocalPlayer me) {
        return (me.isInWater() || me.isInLava()) && RustingBody.hasMetalBody(me) && !me.getAbilities().flying
                && !me.isPassenger() && !me.isSpectator() && !me.isFallFlying();
    }

    // A conta do vanilla, com Passos Profundos (eficiência de movimento na água) puxando o freio para o mesmo valor
    private static float waterDrag(LocalPlayer me, float drag) {
        float efficiency = (float) me.getAttributeValue(Attributes.WATER_MOVEMENT_EFFICIENCY);
        if (!me.onGround()) {
            efficiency *= 0.5F;
        }
        return efficiency > 0.0F ? drag + (EFFICIENT_WATER_DRAG - drag) * efficiency : drag;
    }
}
