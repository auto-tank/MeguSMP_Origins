package com.drigohhh.megusmporigins.mediador;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.registry.mediador.MediadorRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Fóton (skill 1 do Mediador Fundamental; o poder do NeoOrigins só roda /megusmp_origins_foton): por 0,7s ele vira luz e dispara
// 18 blocos em linha reta para onde olha (o caminho é o de PhotonPath: atravessa cercas, grades, vidros finos, muros e
// correntes). Nesse tempo ele some (o corpo, a armadura e o item), não toma dano e passa por mobs, jogadores e
// projéteis, deixando um rastro de faíscas brancas. Gasta 1 coxa de fome (a saturação primeiro) e enche 15% da barra de
// Higgs. Ao voltar, 1s de Cegueira e Fraqueza I e 3s de silêncio (o efeito escondido megusmp_origins:deafened). Recarga de 7s;
// não funciona na criticalidade.
// Quem anda é o cliente dele (PhotonClient), sem colisão, pelo mesmo caminho; o servidor também fica sem colisão para
// aceitar o movimento, mas confere a cada tick que ele não entrou num bloco que não é vazado nem foi longe demais.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Photon {
    private static final int COOLDOWN_TICKS = 7 * 20;
    private static final double GAIN = 15.0;
    // 4 de exaustão = 1 ponto de fome (ou de saturação)
    private static final float EXHAUSTION = 8.0f;
    private static final int AFTER_TICKS = 20;
    // O silêncio dura mais que a cegueira e a fraqueza: com 1s quase não dava para notar a falta de som
    private static final int DEAF_TICKS = 3 * 20;
    // O cliente começa a andar um pouco depois do servidor (a latência): a investida dura o caminho e, no máximo, mais
    // esse tanto esperando ele chegar
    private static final int GRACE_TICKS = 20;
    private static final double ARRIVED = 1.5;
    // Andou pelo menos isso num tick: está correndo (a investida anda ~1,3 bloco por tick)
    private static final double MOVING = 0.3;
    private static final double MAX_DRIFT = 2.5;
    private static final double TRAIL_SPACING = 0.4;
    private static final ResourceLocation DASH_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "photon_dash");

    private static final class Dash {
        final Vec3 start;
        final List<Vec3> path;
        final long startedAt;
        Vec3 lastLegal;
        Vec3 lastPos;
        boolean started;

        Dash(Vec3 start, List<Vec3> path, long startedAt) {
            this.start = start;
            this.path = path;
            this.startedAt = startedAt;
            this.lastLegal = start;
            this.lastPos = start;
        }
    }

    // Só no servidor: as investidas em andamento e a contagem de apertos no último uso (segurar a tecla não repete)
    private static final Map<UUID, Dash> DASHES = new HashMap<>();
    private static final Map<UUID, Integer> LAST_PRESS = new HashMap<>();

    private Photon() {}

    // Vale nos dois lados: o atributo é sincronizado
    public static boolean isDashing(Player player) {
        return player.getAttributeValue(MediadorRegistry.PHOTON) > 0;
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_foton")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    press(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static boolean freshPress(ServerPlayer player) {
        int presses = SkillKeyPayload.presses(player);
        Integer last = LAST_PRESS.put(player.getUUID(), presses);
        return last == null || presses > last;
    }

    private static void press(ServerPlayer player) {
        if (!HiggsMeter.isMediador(player) || !freshPress(player) || DASHES.containsKey(player.getUUID())
                || player.isSpectator() || player.isDeadOrDying()) {
            return;
        }
        if (HiggsMeter.isCritical(player)) {
            player.displayClientMessage(Component.literal("Sua massa não deixa você virar luz"), true);
            return;
        }
        long now = player.level().getGameTime();
        long remaining = player.getData(MediadorRegistry.PHOTON_COOLDOWN_END) - now;
        if (remaining > 0) {
            player.displayClientMessage(Component.literal("Fóton em recarga (" + (remaining + 19) / 20 + "s)"), true);
            return;
        }
        player.stopRiding();
        player.stopFallFlying();
        List<Vec3> path = PhotonPath.trace(player, player.position(), player.getLookAngle());
        if (path.isEmpty()) {
            player.displayClientMessage(Component.literal("Não há espaço para a luz passar"), true);
            return;
        }
        DASHES.put(player.getUUID(), new Dash(player.position(), path, now));
        AttributeInstance photon = player.getAttribute(MediadorRegistry.PHOTON);
        if (photon != null && photon.getModifier(DASH_ID) == null) {
            photon.addTransientModifier(new AttributeModifier(DASH_ID, 1.0, AttributeModifier.Operation.ADD_VALUE));
        }
        player.noPhysics = true;
        player.setInvisible(true);
        player.fallDistance = 0.0f;
        player.causeFoodExhaustion(EXHAUSTION);
        player.setData(MediadorRegistry.PHOTON_COOLDOWN_END, now + COOLDOWN_TICKS);
        flash(player);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_POWER_SELECT,
                SoundSource.PLAYERS, 1.0f, 1.8f);
        HiggsMeter.fill(player, GAIN);
    }

    // O relógio acima da fome: só os 7s de recarga, em cinza, desde o uso
    @SubscribeEvent
    public static void onClockTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean mediador = HiggsMeter.isMediador(player);
        long end = 0L;
        if (mediador) {
            // O relógio do mundo pode ter voltado: o fim da recarga nunca passa de 7s à frente
            SkillClocks.clampStoredTime(player, MediadorRegistry.PHOTON_COOLDOWN_END, COOLDOWN_TICKS);
            end = player.getData(MediadorRegistry.PHOTON_COOLDOWN_END);
        }
        SkillClocks.sync(player, SkillClock.PHOTON, mediador, 0L, 0, 0L, 0, end, COOLDOWN_TICKS);
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Dash dash = DASHES.get(player.getUUID());
        if (dash == null) {
            return;
        }
        if (player.isDeadOrDying() || player.isSpectator() || !HiggsMeter.isMediador(player)) {
            end(player, dash, false);
            return;
        }
        // Sem colisão até o próximo tick, quando chegam os movimentos do cliente (o Player.tick desliga de novo)
        player.noPhysics = true;
        player.fallDistance = 0.0f;
        player.setInvisible(true);
        Vec3 pos = player.position();
        int hit = PhotonPath.hitAt(player, pos);
        if (hit == PhotonPath.BLOCKED || pos.distanceTo(dash.start) > PhotonPath.LENGTH + MAX_DRIFT) {
            teleport(player, dash.lastLegal);
            pos = dash.lastLegal;
        } else if (hit == PhotonPath.FREE) {
            dash.lastLegal = pos;
        }
        double moved = pos.distanceTo(dash.lastPos);
        trail((ServerLevel) player.level(), dash.lastPos, pos, player.getBbHeight() / 2);
        dash.lastPos = pos;
        if (moved >= MOVING) {
            dash.started = true;
        }

        // Acaba quando ele chega (ou para de correr) depois de começar a andar, ou, no máximo, um pouco depois do tempo
        long elapsed = player.level().getGameTime() - dash.startedAt;
        boolean arrived = dash.started && (moved < MOVING || pos.distanceTo(dash.path.getLast()) <= ARRIVED);
        if (elapsed >= dash.path.size() && (arrived || elapsed >= dash.path.size() + GRACE_TICKS)) {
            end(player, dash, true);
        }
    }

    private static void end(ServerPlayer player, Dash dash, boolean landed) {
        DASHES.remove(player.getUUID());
        AttributeInstance photon = player.getAttribute(MediadorRegistry.PHOTON);
        if (photon != null && photon.getModifier(DASH_ID) != null) {
            photon.removeModifier(DASH_ID);
        }
        player.setInvisible(player.hasEffect(MobEffects.INVISIBILITY));
        player.fallDistance = 0.0f;
        if (!landed) {
            return;
        }
        // Terminou dentro de uma cerca ou grade (o caminho do cliente saiu um pouco diferente): vai para o fim do caminho
        if (PhotonPath.hitAt(player, player.position()) != PhotonPath.FREE) {
            teleport(player, dash.path.getLast());
        }
        player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, AFTER_TICKS, 0, false, false, true));
        player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, AFTER_TICKS, 0, false, false, true));
        player.addEffect(new MobEffectInstance(MediadorRegistry.DEAFENED, DEAF_TICKS, 0, false, false, false));
        flash(player);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE,
                SoundSource.PLAYERS, 1.0f, 1.5f);
    }

    private static void teleport(ServerPlayer player, Vec3 pos) {
        player.connection.teleport(pos.x, pos.y, pos.z, player.getYRot(), player.getXRot());
    }

    private static void flash(ServerPlayer player) {
        ((ServerLevel) player.level()).sendParticles(ParticleTypes.FLASH, player.getX(), player.getY() + player.getBbHeight() / 2,
                player.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
    }

    // As faíscas brancas no caminho, no meio da altura do corpo
    private static void trail(ServerLevel level, Vec3 from, Vec3 to, double height) {
        double distance = from.distanceTo(to);
        int points = Math.max(1, (int) Math.ceil(distance / TRAIL_SPACING));
        for (int i = 0; i <= points; i++) {
            Vec3 point = from.lerp(to, (double) i / points);
            level.sendParticles(ParticleTypes.END_ROD, point.x, point.y + height, point.z, 1, 0.08, 0.15, 0.08, 0.01);
        }
    }

    // ===== Intocável durante a investida =====

    // Nada causa dano nele (só o void e o /kill)
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof Player player && isDashing(player)
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setCanceled(true);
        }
    }

    // Flechas e outros projéteis atravessam
    @SubscribeEvent
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        if (event.getRayTraceResult() instanceof EntityHitResult hit
                && hit.getEntity() instanceof Player player && isDashing(player)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_PRESS.remove(event.getEntity().getUUID());
        Dash dash = DASHES.get(event.getEntity().getUUID());
        if (dash != null && event.getEntity() instanceof ServerPlayer player) {
            end(player, dash, false);
        }
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        Dash dash = DASHES.get(event.getEntity().getUUID());
        if (dash != null && event.getEntity() instanceof ServerPlayer player) {
            end(player, dash, false);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        DASHES.clear();
        LAST_PRESS.clear();
    }
}
