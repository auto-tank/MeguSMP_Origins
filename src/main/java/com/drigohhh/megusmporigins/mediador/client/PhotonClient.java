package com.drigohhh.megusmporigins.mediador.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.mediador.Photon;
import com.drigohhh.megusmporigins.mediador.PhotonPath;
import com.drigohhh.megusmporigins.registry.mediador.MediadorRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.client.extensions.common.IClientMobEffectExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

import java.util.List;

// Fóton, lado do cliente (o estado vem do atributo sincronizado megusmp_origins:photon, ver Photon):
// - o cliente de quem usou faz a investida: calcula o mesmo caminho do servidor (PhotonPath) no momento em que ela
//   começa e anda por ele sem colisão, um ponto por tick, ignorando as teclas de movimento;
// - quem está virando luz não é desenhado para ninguém (nem a mão dele em primeira pessoa);
// - surdo (megusmp_origins:deafened, 1s depois da investida): nenhum som novo toca e os que estavam tocando ficam pausados.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class PhotonClient {
    // A investida do próprio jogador: os pontos que faltam andar
    private static List<Vec3> path;
    private static int index;
    private static boolean wasDashing;
    private static boolean soundsPaused;

    private PhotonClient() {}

    // Antes do movimento do tick (o Player.tick já desligou a falta de colisão; aqui ela volta até o movimento)
    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!(event.getEntity() instanceof LocalPlayer player) || player != Minecraft.getInstance().player) {
            return;
        }
        boolean dashing = Photon.isDashing(player);
        if (dashing && !wasDashing) {
            path = PhotonPath.trace(player, player.position(), player.getLookAngle());
            index = 0;
        }
        wasDashing = dashing;
        if (!dashing || path == null) {
            path = null;
            return;
        }
        if (index > path.size()) {
            return;
        }
        Input input = event.getInput();
        input.forwardImpulse = 0.0f;
        input.leftImpulse = 0.0f;
        input.up = false;
        input.down = false;
        input.left = false;
        input.right = false;
        input.jumping = false;
        input.shiftKeyDown = false;
        if (index == path.size()) {
            // Chegou: a luz para na hora, sem embalo
            player.setDeltaMovement(Vec3.ZERO);
            index++;
            return;
        }
        Vec3 target = path.get(index++);
        player.noPhysics = true;
        player.setDeltaMovement(target.subtract(player.position()));
    }

    // ===== Sumir =====

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (Photon.isDashing(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me != null && Photon.isDashing(me)) {
            event.setCanceled(true);
        }
    }

    // ===== Surdo =====

    private static boolean isLocalDeaf() {
        LocalPlayer me = Minecraft.getInstance().player;
        return me != null && me.hasEffect(MediadorRegistry.DEAFENED);
    }

    @SubscribeEvent
    public static void onPlaySound(PlaySoundEvent event) {
        if (event.getSound() != null && isLocalDeaf()) {
            event.setSound(null);
        }
    }

    // Os sons que já tocavam ficam pausados enquanto ele estiver surdo (se o jogo estiver pausado no menu, quem volta
    // os sons é o próprio jogo ao despausar)
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        boolean deaf = isLocalDeaf();
        if (deaf && !soundsPaused) {
            minecraft.getSoundManager().pause();
            soundsPaused = true;
        } else if (!deaf && soundsPaused) {
            if (!minecraft.isPaused()) {
                minecraft.getSoundManager().resume();
            }
            soundsPaused = false;
        }
    }

    @SubscribeEvent
    public static void onRegisterClientExtensions(RegisterClientExtensionsEvent event) {
        event.registerMobEffect(new IClientMobEffectExtensions() {
            @Override
            public boolean isVisibleInInventory(MobEffectInstance instance) {
                return false;
            }

            @Override
            public boolean isVisibleInGui(MobEffectInstance instance) {
                return false;
            }
        }, MediadorRegistry.DEAFENED.get());
    }
}
