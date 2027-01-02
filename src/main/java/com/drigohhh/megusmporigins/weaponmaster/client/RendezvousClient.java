package com.drigohhh.megusmporigins.weaponmaster.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.client.GrayPlayerRender;
import com.drigohhh.megusmporigins.client.TintedPlayerRender;
import com.drigohhh.megusmporigins.weaponmaster.Irreverence;
import com.drigohhh.megusmporigins.weaponmaster.Rendezvous;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Vector3f;

// Magnum Opus: Rendezvous, lado do cliente (o estado vem do atributo megusmp_origins:rendezvous):
// - caído: a skin em preto e branco para todos (GrayPlayerRender), e a câmera dele travada. Os comandos já estão presos
//   pelo Stun, e a tela em preto e branco é do OutOfDraftView;
// - no Irreverence and Opposition, o salto é dele: quando para de subir fica preso no ar, sem gravidade nem comandos de
//   andar, mirando (SlamMarker), até a descida, em linha reta para o ponto que o servidor mandou (slamTo);
// - na forma, fagulhas nas cores da Ômega em volta dele (só no cliente, sem pacotes).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class RendezvousClient {
    // Com essa sensibilidade a conta vanilla (sensibilidade × 0,6 + 0,2) dá zero: o mouse não gira a câmera
    private static final double FROZEN_SENSITIVITY = -(double) 0.2F / (double) 0.6F;
    private static final double PARTICLE_RANGE_SQR = 48.0 * 48.0;
    // Se o empurrão para cima não chegar, ele fica parado onde está
    private static final int LIFT_TIMEOUT = 10;
    private static final DustParticleOptions CYAN = new DustParticleOptions(new Vector3f(0.11f, 0.94f, 0.91f), 0.7f);
    private static final DustParticleOptions PURPLE = new DustParticleOptions(new Vector3f(0.42f, 0.33f, 0.65f), 0.8f);

    // O salto do próprio jogador: há quantos ticks, se já subiu e se já está preso no alto
    private static int leapTicks;
    private static boolean lifted;
    private static boolean holding;
    // A descida: para onde, e se um bloco fechou o caminho (daí em diante é reto para baixo)
    private static Vec3 slamTarget;
    private static boolean slamming;
    private static boolean blocked;

    private RendezvousClient() {}

    // ===== Preto e branco =====

    // LOWEST: se outro poder já escondeu o jogador (cancelando o evento), ele continua escondido
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (!TintedPlayerRender.isRedrawing() && Rendezvous.isFrozen(event.getEntity())) {
            GrayPlayerRender.redraw(event);
        }
    }

    @SubscribeEvent
    public static void onTurn(CalculatePlayerTurnEvent event) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me != null && Rendezvous.isFrozen(me)) {
            event.setMouseSensitivity(FROZEN_SENSITIVITY);
            event.setCinematicCameraEnabled(false);
        }
    }

    // ===== O salto =====

    // Antes de o vanilla mover o jogador neste tick
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Pre event) {
        if (!(event.getEntity() instanceof LocalPlayer me) || me != Minecraft.getInstance().player) {
            return;
        }
        if (Rendezvous.isSlamming(me)) {
            slamming = true;
            blocked |= me.onGround() || me.horizontalCollision || slamTarget == null;
            me.setDeltaMovement(Irreverence.slamVelocity(me.position(), blocked ? me.position() : slamTarget, blocked));
            return;
        }
        blocked = false;
        if (slamming) {
            // Bateu no chão: para ali, em vez de escorregar com o impulso
            slamming = false;
            me.setDeltaMovement(0.0, Math.min(me.getDeltaMovement().y, 0.0), 0.0);
        }
        if (!Rendezvous.isLeaping(me)) {
            leapTicks = 0;
            lifted = false;
            holding = false;
            slamTarget = null;
            return;
        }
        Vec3 velocity = me.getDeltaMovement();
        lifted |= velocity.y > 0.1;
        holding |= lifted && velocity.y <= 0.02 || ++leapTicks >= LIFT_TIMEOUT && !lifted;
        me.setDeltaMovement(0.0, holding ? 0.0 : velocity.y, 0.0);
    }

    // O servidor escolheu onde ele vai cair (IrreverenceSlamPayload); chega pouco antes de o estado mudar
    public static void slamTo(Vec3 target) {
        slamTarget = target;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!(event.getEntity() instanceof LocalPlayer me) || me != Minecraft.getInstance().player
                || !Rendezvous.isLeaping(me) && !Rendezvous.isSlamming(me)) {
            return;
        }
        Input input = event.getInput();
        input.up = false;
        input.down = false;
        input.left = false;
        input.right = false;
        input.jumping = false;
        input.forwardImpulse = 0.0f;
        input.leftImpulse = 0.0f;
    }

    // ===== As fagulhas da forma =====

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.player == null || minecraft.isPaused()) {
            return;
        }
        for (AbstractClientPlayer player : level.players()) {
            // Em primeira pessoa, as dele mesmo só atrapalhariam a vista
            if (!Rendezvous.isInForm(player) || player.isInvisible() || player.distanceToSqr(minecraft.player) > PARTICLE_RANGE_SQR
                    || player == minecraft.player && minecraft.options.getCameraType().isFirstPerson()) {
                continue;
            }
            RandomSource random = player.getRandom();
            double x = player.getRandomX(0.8);
            double y = player.getRandomY();
            double z = player.getRandomZ(0.8);
            level.addParticle(random.nextBoolean() ? CYAN : PURPLE, x, y, z, 0.0, 0.0, 0.0);
            if (random.nextInt(4) == 0) {
                level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, x, y, z, 0.0, 0.04, 0.0);
            }
        }
    }
}
