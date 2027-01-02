package com.drigohhh.megusmporigins.weaponmaster;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.darkslayer.DarkSlayer;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.network.IrreverenceSlamPayload;
import com.drigohhh.megusmporigins.skillclock.Cooldowns;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.Fling;
import com.drigohhh.megusmporigins.util.Modifiers;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;

import java.util.List;
import java.util.Map;
import java.util.UUID;

// Magnum Opus: Irreverence and Opposition, a ativa que toma o lugar do Blade Domain (a mesma tecla) na forma do Magnum
// Opus: Rendezvous (Rendezvous):
// - 1º uso: ele bate com a Ômega no chão e se impulsiona HEIGHT (5) blocos para cima. Lá em cima fica parado no ar, sem
//   limite de tempo, até usar de novo (ou a forma acabar). O próprio cliente dele o segura no alto da subida
//   (RendezvousClient); aqui a gravidade só sai depois, senão o servidor o expulsaria por voar. Enquanto isso ele mira:
//   um círculo no chão, só para ele, mostra onde vai cair (SlamMarker).
// - 2º uso: despenca para onde a mira aponta (aim), a no máximo MAX_SHIFT (5) blocos para qualquer lado, e, ao bater no
//   chão, causa DAMAGE (12,5 corações, respeitando a armadura) a todos os inimigos a RADIUS (3) blocos e os joga para o ar
//   por 1s. Poupa os aliados e quem está atrás de uma parede. Ele não leva dano de queda. O servidor escolhe o ponto na
//   hora do uso e o manda ao cliente (IrreverenceSlamPayload), que é quem move o jogador.
// - Recarga: COOLDOWN_TICKS (10s) a partir do impacto, só na memória.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Irreverence {
    private static final ResourceKey<DamageType> DAMAGE_TYPE =
            ResourceKey.create(Registries.DAMAGE_TYPE, MeguSMPOrigins.id("irreverence"));
    private static final String NAME = "Irreverence and Opposition";
    private static final double HEIGHT = 5.0;
    private static final Vec3 UP = new Vec3(0.0, 1.0, 0.0);
    // O chão precisa estar a menos disto dos pés (ele pode estar pulando ou descendo um degrau)
    private static final double GROUND_REACH = 1.5;
    private static final int MAX_RISE_TICKS = 30;
    // Com a conexão ruim os movimentos dele chegam aos trancos: só depois de tantos ticks parado a subida (ou a queda) acabou
    private static final int RISE_OVER_TICKS = 6;
    private static final int SLAM_STUCK_TICKS = 10;
    private static final double LIFTED = 0.5;
    private static final double SLAM_SPEED = 2.2;
    private static final int MAX_SLAM_TICKS = 60;
    // Até onde a mira leva a queda, na horizontal, e até onde ela enxerga
    private static final double MAX_SHIFT = 5.0;
    private static final double AIM_RANGE = 64.0;
    // Mirando numa parede ele cai ao pé dela: o meio do corpo fica a esta distância
    private static final double WALL_GAP = 0.31;
    public static final double RADIUS = 3.0;
    private static final double BELOW = 1.5;
    private static final double ABOVE = 2.5;
    private static final float DAMAGE = 25.0f;
    // A velocidade para cima que deixa alguém 20 ticks no ar, com a gravidade e o arrasto do vanilla
    private static final double ONE_SECOND_UP = 0.8;
    private static final int COOLDOWN_TICKS = 10 * 20;
    private static final int SLOW_FALLING_TICKS = 5 * 20;
    private static final ResourceLocation GRAVITY_ID = MeguSMPOrigins.id("irreverence_gravity");

    private static final class Leap {
        final double startY;
        int ticks;
        // O cliente dele já começou a subir, e já começou a cair (com ping, demora)
        boolean lifted;
        boolean falling;
        // Há quantos ticks seguidos ele não sobe mais (ou, caindo, não se move)
        int stalled;
        boolean hovering;
        boolean slamming;
        Vec3 last;

        Leap(Vec3 start) {
            this.startY = start.y;
            this.last = start;
        }
    }

    // Só no servidor
    private static final Map<UUID, Leap> LEAPS = PlayerMemory.untilServerStops();
    private static final Cooldowns COOLDOWN = new Cooldowns();

    private Irreverence() {}

    static boolean isInTheAir(ServerPlayer player) {
        return LEAPS.containsKey(player.getUUID());
    }

    static boolean isSlamming(ServerPlayer player) {
        Leap leap = LEAPS.get(player.getUUID());
        return leap != null && leap.slamming;
    }

    // A tecla do Blade Domain, na forma (BladeDomain.pressDomain)
    static void press(ServerPlayer player) {
        if (!Rendezvous.hasRisen(player)) {
            return;
        }
        Leap leap = LEAPS.get(player.getUUID());
        if (leap != null) {
            // Antes de sair do chão não há de onde cair
            if (!leap.slamming && (leap.lifted || leap.hovering)) {
                slam(player, leap);
            }
            return;
        }
        long left = COOLDOWN.remaining(player);
        if (left > 0L) {
            refuse(player, NAME + " em recarga: " + (left + 19) / 20 + "s");
        } else if (player.isPassenger() || !isNearGround(player)) {
            refuse(player, "Você precisa do chão para se impulsionar");
        } else {
            leap(player);
        }
    }

    private static void refuse(ServerPlayer player, String why) {
        player.displayClientMessage(Component.literal(why).withStyle(ChatFormatting.GRAY), true);
    }

    private static boolean isNearGround(ServerPlayer player) {
        return player.onGround() || !player.level().noCollision(player, player.getBoundingBox().expandTowards(0.0, -GROUND_REACH, 0.0));
    }

    private static void leap(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        LEAPS.put(player.getUUID(), new Leap(player.position()));
        Omega.select(player);
        Fling.launch(player, Fling.velocity(player, UP, HEIGHT));
        DarkSlayer.swingYamato(player);
        level.levelEvent(LevelEvent.PARTICLES_SMASH_ATTACK, player.getOnPos(), 250);
        DarkSlayer.sound(level, player.position(), SoundEvents.MACE_SMASH_GROUND, 1.2f, 0.9f);
        DarkSlayer.sound(level, player.position(), SoundEvents.BREEZE_JUMP, 1.2f, 0.7f);
    }

    private static void slam(ServerPlayer player, Leap leap) {
        leap.slamming = true;
        leap.ticks = 0;
        leap.stalled = 0;
        Modifiers.remove(player, Attributes.GRAVITY, GRAVITY_ID);
        Omega.select(player);
        Vec3 target = aim(player);
        IrreverenceSlamPayload.send(player, target);
        Fling.launch(player, slamVelocity(player.position(), target, false));
        DarkSlayer.swingYamato(player);
        DarkSlayer.sound(player.serverLevel(), player.position(), SoundEvents.TRIDENT_RIPTIDE_3.value(), 1.2f, 0.6f);
    }

    // A cada tick da forma (Rendezvous)
    static void tick(ServerPlayer player) {
        Leap leap = LEAPS.get(player.getUUID());
        if (leap == null) {
            return;
        }
        leap.ticks++;
        double y = player.getY();
        boolean still = player.position().distanceToSqr(leap.last) < 1.0E-4;
        boolean descending = y < leap.last.y;
        leap.last = player.position();
        player.resetFallDistance();
        if (leap.slamming) {
            leap.falling |= !still;
            leap.stalled = leap.falling && still ? leap.stalled + 1 : 0;
            // O chão, um bloco que o segurou no caminho ou um líquido
            if (leap.ticks > 1 && player.onGround() || leap.stalled >= SLAM_STUCK_TICKS || player.isInWater() || player.isInLava()
                    || leap.ticks >= MAX_SLAM_TICKS) {
                impact(player);
            }
            return;
        }
        leap.lifted |= y > leap.startY + LIFTED;
        leap.stalled = leap.lifted && (still || descending) ? leap.stalled + 1 : 0;
        leap.hovering |= leap.stalled >= RISE_OVER_TICKS || leap.ticks >= MAX_RISE_TICKS;
        if (leap.hovering) {
            Modifiers.set(player, Attributes.GRAVITY, GRAVITY_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        }
        if (leap.ticks % 3 == 0) {
            ParticleBatch batch = new ParticleBatch(player.serverLevel());
            batch.add(Rendezvous.CYAN, player.getX(), y - 0.1, player.getZ(), 4, 0.3, 0.05, 0.3, 0.0);
            batch.add(ParticleTypes.SOUL_FIRE_FLAME, player.getX(), y - 0.1, player.getZ(), 2, 0.25, 0.05, 0.25, 0.01);
            batch.send();
        }
    }

    // ===== A mira (vale nos dois lados: o cliente mostra, o servidor decide) =====

    // O ponto do chão para onde ele aponta, a no máximo MAX_SHIFT blocos dele na horizontal. Mirando mais longe, no céu ou
    // num lugar mais alto que ele, é o chão embaixo do limite naquela direção
    public static Vec3 aim(Player player) {
        Vec3 feet = player.position();
        Vec3 eyes = player.getEyePosition();
        BlockHitResult seen = clip(player, eyes, eyes.add(player.getLookAngle().scale(AIM_RANGE)));
        boolean block = seen.getType() == HitResult.Type.BLOCK;
        Vec3 point = seen.getLocation();
        if (block && seen.getDirection().getAxis().isHorizontal()) {
            point = point.relative(seen.getDirection(), WALL_GAP);
        }
        Vec3 shift = new Vec3(point.x - feet.x, 0.0, point.z - feet.z);
        double distance = shift.horizontalDistance();
        if (block && seen.getDirection() == Direction.UP && distance <= MAX_SHIFT && point.y <= feet.y + 0.01) {
            return point;
        }
        if (distance > MAX_SHIFT) {
            shift = shift.scale(MAX_SHIFT / distance);
        }
        Vec3 above = feet.add(shift.x, 0.1, shift.z);
        return clip(player, above, above.add(0.0, -AIM_RANGE, 0.0)).getLocation();
    }

    private static BlockHitResult clip(Player player, Vec3 from, Vec3 to) {
        return player.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, player));
    }

    // O passo deste tick da queda: em linha reta até o alvo. Já em cima dele, ou com o caminho fechado (straight), reto para
    // baixo
    public static Vec3 slamVelocity(Vec3 at, Vec3 target, boolean straight) {
        Vec3 path = target.subtract(at);
        if (straight || path.horizontalDistance() < 0.05) {
            return new Vec3(0.0, -SLAM_SPEED, 0.0);
        }
        // O último passo para exatamente no ponto: o jogo move primeiro na vertical, e passar dele na beira de um bloco faria
        // o jogador bater na lateral em vez de cair em cima
        double length = path.length();
        Vec3 step = length <= SLAM_SPEED ? path : path.scale(SLAM_SPEED / length);
        // Um chão na altura dos pés, um fio acima: sobe logo, e mais que o mínimo que o jogo aceita mover
        return path.y > 0.0 ? new Vec3(step.x, path.y + 0.01, step.z) : step;
    }

    // Onde a queda até esse alvo termina de verdade: um degrau, uma parede ou a água no caminho contam
    public static Vec3 landing(Player player, Vec3 target) {
        Vec3 at = player.position();
        AABB box = player.getBoundingBox();
        boolean straight = false;
        for (int i = 0; i < MAX_SLAM_TICKS && player.level().getFluidState(BlockPos.containing(at)).isEmpty(); i++) {
            Vec3 step = slamVelocity(at, target, straight);
            Vec3 moved = Entity.collideBoundingBox(player, step, box, player.level(), List.of());
            at = at.add(moved);
            box = box.move(moved);
            if (step.y < 0.0 && moved.y > step.y + 1.0E-5) {
                break;
            }
            straight |= Math.abs(moved.x - step.x) > 1.0E-5 || Math.abs(moved.z - step.z) > 1.0E-5;
        }
        return at;
    }

    // ===== O impacto =====

    private static void impact(ServerPlayer player) {
        LEAPS.remove(player.getUUID());
        COOLDOWN.start(player, COOLDOWN_TICKS);
        player.resetFallDistance();
        ServerLevel level = player.serverLevel();
        AABB area = new AABB(player.getX() - RADIUS, player.getY() - BELOW, player.getZ() - RADIUS,
                player.getX() + RADIUS, player.getY() + ABOVE, player.getZ() + RADIUS);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area,
                living -> MediadorAllies.isHarmableFoe(player, living) && isInReach(player, living))) {
            if (DarkSlayer.strike(target, DarkSlayer.damage(player, DAMAGE_TYPE, player), DAMAGE)) {
                double up = ONE_SECOND_UP * Math.max(0.0, 1.0 - target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
                if (up > 0.0) {
                    Fling.launch(target, new Vec3(0.0, up, 0.0));
                }
            }
        }

        level.levelEvent(LevelEvent.PARTICLES_SMASH_ATTACK, player.getOnPos(), 750);
        ParticleBatch batch = new ParticleBatch(level);
        for (int i = 0; i < 48; i++) {
            double angle = i * Mth.TWO_PI / 48;
            double x = Math.cos(angle);
            double z = Math.sin(angle);
            batch.add(i % 2 == 0 ? Rendezvous.CYAN : Rendezvous.PURPLE, player.getX() + x * RADIUS, player.getY() + 0.2,
                    player.getZ() + z * RADIUS, 2, 0.1, 0.15, 0.1, 0.0);
            batch.add(ParticleTypes.SOUL_FIRE_FLAME, player.getX() + x * 0.4, player.getY() + 0.1, player.getZ() + z * 0.4, 0,
                    x, 0.08, z, 0.3);
        }
        batch.send();
        DarkSlayer.sound(level, player.position(), SoundEvents.MACE_SMASH_GROUND_HEAVY, 2.0f, 0.8f);
        DarkSlayer.sound(level, player.position(), SoundEvents.WARDEN_ATTACK_IMPACT, 1.5f, 0.5f);
    }

    private static boolean isInReach(ServerPlayer player, LivingEntity target) {
        double flat = target.position().subtract(player.position()).horizontalDistance() - target.getBbWidth() * 0.5;
        return flat <= RADIUS && player.hasLineOfSight(target);
    }

    // A forma acabou com ele no ar: desce devagar
    static void stop(ServerPlayer player) {
        Modifiers.remove(player, Attributes.GRAVITY, GRAVITY_ID);
        if (LEAPS.remove(player.getUUID()) != null && player.isAlive()) {
            player.resetFallDistance();
            player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, SLOW_FALLING_TICKS, 0, false, false, true));
        }
    }

    // A queda do salto não machuca (o pouso chega aqui antes do impacto)
    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && isInTheAir(player)) {
            event.setCanceled(true);
        }
    }

    // No ar o anel fica cheio (até o fim da forma, se ele não usar de novo); depois, a recarga. Só na forma
    public static void syncClock(ServerPlayer player) {
        boolean inTheAir = isInTheAir(player);
        SkillClocks.sync(player, SkillClock.IRREVERENCE, Rendezvous.hasRisen(player), inTheAir ? Rendezvous.formEnd(player) : 0L,
                COOLDOWN_TICKS, 0L, 0, COOLDOWN.end(player), COOLDOWN_TICKS);
    }
}
