package com.drigohhh.megusmporigins.skyborn;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.skyborn.SkyLanceEntity;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.network.SkybornFxPayload;
import com.drigohhh.megusmporigins.registry.oraculo.OraculoRegistry;
import com.drigohhh.megusmporigins.registry.skyborn.SkybornRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Amanhecer: Paradeiro dos Sonhos (tecla 2 da Skyborn; o poder do NeoOrigins só roda /megusmp_origins_dream_lance).
// - A lança se forma acima do ombro em MANIFEST_TICKS (a luz dourada correndo da ponta ao cabo, o som subindo) e é
//   arremessada (SkyLanceEntity) até SkyLanceEntity.RANGE blocos, deixando um rastro de luz. As asas brilham em dourado
//   do começo até a corrente acabar (Skyborn.setGlow).
// - Acertando (jogadores e mobs, menos o time): HIT_DAMAGE e o Sangramento do Oráculo por BLEED_TICKS; a lança fica cravada
//   e a corrente branca liga o alvo à mão dela. O alvo não passa de TETHER blocos dela: se passar, é arrastado de volta
//   (ela pode sair voando de elytra levando-o junto). Em LATCHED_TICKS sem fazer nada, a lança e a corrente somem.
// - Com a lança presa, um toque na tecla puxa o alvo até ela (para se bater num bloco), amarrado com a corrente branca
//   enrolada no corpo, e ele fica atordoado (Stun: não anda, não bate, não usa nada) durante o puxão (jogadores) e por
//   STUN_TICKS depois, ainda amarrado; segurando a tecla por HOLD_TICKS, o whiplash: o alvo sobe WHIP_HEIGHT blocos e desce com tudo,
//   levando o dano de queda normal + WHIP_DAMAGE, com um rastro de luz no ar e o impacto da maça (as partículas, o som e
//   o empurrão em quem está perto, como o golpe da maça vanilla), a onda de choque branca e a tremida leve (SkybornFx).
// - Recarga: 31,5s quando a corrente acaba (puxão, whiplash, tempo esgotado, alvo sumiu); errando, metade. Salva com ela.
//   O relógio (SkillClock.DREAM_LANCE) mostra o tempo da corrente e depois a recarga.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class DreamLance {
    private static final int MANIFEST_TICKS = SkyLanceEntity.MANIFEST_TICKS;
    private static final double FX_RANGE = 64.0;
    private static final String GLOW = "dream_lance";
    private static final float HIT_DAMAGE = 5.0f;
    private static final int BLEED_TICKS = 3 * 20;
    private static final int LATCHED_TICKS = 25 * 20;
    private static final double TETHER = 25.0;
    private static final int HOLD_TICKS = 10;
    private static final double PULL_SPEED = 1.4;
    private static final double PULL_STOP_DISTANCE = 2.0;
    private static final int PULL_MAX_TICKS = 40;
    private static final int STUN_TICKS = 30;
    private static final double WHIP_HEIGHT = 6.0;
    private static final double WHIP_UP_SPEED = 1.0;
    private static final double WHIP_DOWN_SPEED = 3.0;
    private static final int WHIP_MAX_TICKS = 40;
    private static final float WHIP_DAMAGE = 4.0f;
    private static final double SMASH_RADIUS = 3.5;
    private static final int COOLDOWN_TICKS = 630;
    private static final int MISS_COOLDOWN_TICKS = COOLDOWN_TICKS / 2;
    private static final DustParticleOptions LIGHT = new DustParticleOptions(new Vector3f(1.0f, 1.0f, 1.0f), 1.0f);

    private enum Phase { MANIFEST, FLYING, LATCHED, PULLING, WHIP_UP, WHIP_DOWN }

    private static final class Lance {
        Phase phase = Phase.MANIFEST;
        int phaseTicks;
        SkyLanceEntity entity;
        LivingEntity target;
        long latchedAt;
        // Segurando a tecla com a lança presa: há quantos ticks (-1 = não está decidindo entre toque e whiplash)
        int holding = -1;
        double whipStartY;
    }

    // Só no servidor
    private static final Map<UUID, Lance> LANCES = new HashMap<>();
    private static final Map<UUID, Integer> COOLDOWN_PHASE = new HashMap<>();

    private DreamLance() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_dream_lance")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void use(ServerPlayer player) {
        if (!Skyborn.isSkyborn(player) || !SkillClocks.freshPress(player, SkillClock.DREAM_LANCE)
                || player.isSpectator() || player.isDeadOrDying()) {
            return;
        }
        Lance lance = LANCES.get(player.getUUID());
        if (lance != null) {
            // Com a lança presa: toque puxa, segurar faz o whiplash (decidido em tickLatched; num toque rápido a tecla já
            // chega solta aqui, ver SkillKeyPayload)
            if (lance.phase == Phase.LATCHED && lance.holding < 0) {
                if (SkillKeyPayload.isHeld(player)) {
                    lance.holding = 0;
                } else {
                    startPull(lance);
                }
            }
            return;
        }
        SkillClocks.clampStoredTime(player, SkybornRegistry.LANCE_COOLDOWN_END, COOLDOWN_TICKS);
        if (SkillClocks.refuseIfCooling(player, player.getData(SkybornRegistry.LANCE_COOLDOWN_END), 0,
                "Paradeiro dos Sonhos")) {
            return;
        }
        // A lança se formando acima do ombro (e a luz correndo nela, SkyLanceRenderer)
        Lance fresh = new Lance();
        fresh.entity = SkyLanceEntity.manifest(player);
        player.level().addFreshEntity(fresh.entity);
        LANCES.put(player.getUUID(), fresh);
        Skyborn.setGlow(player, GLOW, true);
        player.swing(InteractionHand.MAIN_HAND, true);
        sound(player, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.2f, 1.0f);
        sound(player, SoundEvents.BEACON_POWER_SELECT, 0.8f, 1.8f);
    }

    private static void sound(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
    }

    // ===== A lança e o alvo (chamados pela SkyLanceEntity) =====

    public static void onHit(ServerPlayer owner, SkyLanceEntity entity, LivingEntity target) {
        Lance lance = LANCES.get(owner.getUUID());
        if (lance == null || lance.entity != entity) {
            entity.discard();
            return;
        }
        DamageSource source = owner.damageSources().trident(entity, owner);
        target.hurt(source, HIT_DAMAGE);
        target.addEffect(new MobEffectInstance(OraculoRegistry.BLEEDING, BLEED_TICKS, 0), owner);
        lance.phase = Phase.LATCHED;
        lance.target = target;
        lance.latchedAt = owner.level().getGameTime();
        entity.latch(target);
        owner.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.TRIDENT_HIT,
                SoundSource.PLAYERS, 1.0f, 0.8f);
        owner.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.CHAIN_PLACE,
                SoundSource.PLAYERS, 1.0f, 1.2f);
    }

    public static void onMiss(ServerPlayer owner, SkyLanceEntity entity) {
        Lance lance = LANCES.get(owner.getUUID());
        if (lance == null || lance.entity != entity) {
            entity.discard();
            return;
        }
        ServerLevel level = owner.serverLevel();
        level.sendParticles(LIGHT, entity.getX(), entity.getY(), entity.getZ(), 15, 0.2, 0.2, 0.2, 0.0);
        end(owner, lance, MISS_COOLDOWN_TICKS);
    }

    // ===== A cada tick =====

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (LANCES.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        for (Map.Entry<UUID, Lance> entry : List.copyOf(LANCES.entrySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            Lance lance = entry.getValue();
            if (player == null) {
                if (lance.entity != null) {
                    lance.entity.discard();
                }
                LANCES.remove(entry.getKey());
                continue;
            }
            if (!player.isAlive() || !Skyborn.isSkyborn(player)) {
                end(player, lance, COOLDOWN_TICKS);
                continue;
            }
            lance.phaseTicks++;
            switch (lance.phase) {
                case MANIFEST -> tickManifest(player, lance);
                case FLYING -> {
                    if (lance.entity == null || lance.entity.isRemoved()) {
                        end(player, lance, MISS_COOLDOWN_TICKS);
                    }
                }
                default -> {
                    if (!targetValid(player, lance)) {
                        end(player, lance, COOLDOWN_TICKS);
                    } else {
                        switch (lance.phase) {
                            case LATCHED -> tickLatched(player, lance);
                            case PULLING -> tickPull(player, lance);
                            case WHIP_UP -> tickWhipUp(player, lance);
                            default -> tickWhipDown(player, lance);
                        }
                    }
                }
            }
        }
    }

    private static boolean targetValid(ServerPlayer player, Lance lance) {
        LivingEntity target = lance.target;
        return target != null && target.isAlive() && !target.isRemoved() && target.level() == player.level()
                && lance.entity != null && !lance.entity.isRemoved();
    }

    // A lança se formando na mão; depois, arremessada
    private static void tickManifest(ServerPlayer player, Lance lance) {
        if (lance.entity == null || lance.entity.isRemoved()) {
            end(player, lance, MISS_COOLDOWN_TICKS);
            return;
        }
        // A carga subindo até o arremesso
        if (lance.phaseTicks == MANIFEST_TICKS / 2) {
            sound(player, SoundEvents.AMETHYST_BLOCK_CHIME, 1.5f, 1.6f);
        }
        if (lance.phaseTicks < MANIFEST_TICKS) {
            return;
        }
        lance.entity.throwFromHand(player);
        setPhase(lance, Phase.FLYING);
        player.swing(InteractionHand.MAIN_HAND, true);
        sound(player, SoundEvents.TRIDENT_THROW.value(), 1.2f, 0.9f);
        sound(player, SoundEvents.BELL_BLOCK, 0.9f, 1.8f);
        sound(player, SoundEvents.BREEZE_SHOOT, 0.8f, 1.2f);
    }

    private static void tickLatched(ServerPlayer player, Lance lance) {
        if (lance.holding >= 0) {
            if (!SkillKeyPayload.isHeld(player)) {
                startPull(lance);
                return;
            }
            if (++lance.holding >= HOLD_TICKS) {
                lance.whipStartY = lance.target.getY();
                setPhase(lance, Phase.WHIP_UP);
                lance.entity.setWhipping(true);
                player.level().playSound(null, lance.target.getX(), lance.target.getY(), lance.target.getZ(),
                        SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 1.0f, 0.6f);
                player.level().playSound(null, lance.target.getX(), lance.target.getY(), lance.target.getZ(),
                        SoundEvents.TRIDENT_RIPTIDE_3.value(), SoundSource.PLAYERS, 1.0f, 0.8f);
                return;
            }
        }
        if (player.level().getGameTime() - lance.latchedAt >= LATCHED_TICKS) {
            end(player, lance, COOLDOWN_TICKS);
            return;
        }
        // Amarrado: não passa de TETHER blocos dela
        LivingEntity target = lance.target;
        Vec3 toOwner = player.position().subtract(target.position());
        double distance = toOwner.length();
        if (distance > TETHER) {
            double pull = Math.min(1.5, (distance - TETHER) * 0.5 + 0.2);
            push(target, target.getDeltaMovement().scale(0.5).add(toOwner.normalize().scale(pull)));
        }
    }

    // A corrente se enrola no alvo (amarrado, SkyLanceEntity.setBound) e ele começa a ser puxado
    private static void startPull(Lance lance) {
        lance.holding = -1;
        setPhase(lance, Phase.PULLING);
        if (lance.entity != null) {
            lance.entity.setBound(true);
        }
        if (lance.target != null) {
            lance.target.level().playSound(null, lance.target.getX(), lance.target.getY(), lance.target.getZ(),
                    SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 1.0f, 0.8f);
            lance.target.level().playSound(null, lance.target.getX(), lance.target.getY(), lance.target.getZ(),
                    SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.0f, 0.7f);
        }
    }

    // Puxado até ela, de verdade (não é teleporte): para se bater num bloco
    private static void tickPull(ServerPlayer player, Lance lance) {
        LivingEntity target = lance.target;
        Vec3 toOwner = player.position().subtract(target.position());
        boolean blocked = lance.phaseTicks > 2 && (target.horizontalCollision
                || target.getDeltaMovement().lengthSqr() < 0.01);
        if (toOwner.length() <= PULL_STOP_DISTANCE || blocked || lance.phaseTicks > PULL_MAX_TICKS) {
            push(target, Vec3.ZERO);
            Stun.apply(target, STUN_TICKS, false);
            // A lança continua cravada e amarrando o alvo até o atordoamento acabar (a corrente até a mão some)
            if (lance.entity != null) {
                lance.entity.bindFor(STUN_TICKS);
                lance.entity = null;
            }
            end(player, lance, COOLDOWN_TICKS);
            return;
        }
        // Jogador puxado já fica atordoado (não anda, não bate, não usa nada); o mob, só no fim (sem IA ele não seria
        // arrastado)
        if (target instanceof Player) {
            Stun.apply(target, 2, false);
        }
        push(target, toOwner.normalize().scale(PULL_SPEED).add(0.0, 0.08, 0.0));
    }

    private static void tickWhipUp(ServerPlayer player, Lance lance) {
        LivingEntity target = lance.target;
        if (target.getY() >= lance.whipStartY + WHIP_HEIGHT || (lance.phaseTicks > 2 && target.verticalCollision)
                || lance.phaseTicks > WHIP_MAX_TICKS / 2) {
            setPhase(lance, Phase.WHIP_DOWN);
            return;
        }
        push(target, new Vec3(0.0, WHIP_UP_SPEED, 0.0));
    }

    private static void tickWhipDown(ServerPlayer player, Lance lance) {
        LivingEntity target = lance.target;
        if ((lance.phaseTicks > 1 && target.onGround()) || lance.phaseTicks > WHIP_MAX_TICKS) {
            smash(player, target);
            end(player, lance, COOLDOWN_TICKS);
            return;
        }
        push(target, new Vec3(0.0, -WHIP_DOWN_SPEED, 0.0));
    }

    // O impacto: o dano a mais (o de queda vem sozinho), as partículas e o som da maça e o empurrão em quem está perto
    private static void smash(ServerPlayer player, LivingEntity target) {
        ServerLevel level = player.serverLevel();
        DamageSource source = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(SkybornRegistry.WHIPLASH_DAMAGE), player);
        target.hurt(source, WHIP_DAMAGE);
        level.levelEvent(2013, target.getOnPos(), 750);
        level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.MACE_SMASH_GROUND_HEAVY,
                SoundSource.PLAYERS, 1.0f, 1.0f);
        level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ANVIL_LAND,
                SoundSource.PLAYERS, 0.7f, 0.5f);
        // A onda de choque branca pelo chão e a tremida leve, para quem está perto
        Vec3 ground = target.position();
        SkybornFxPayload.send(level, SkybornFxPayload.SHOCKWAVE, ground, (float) SMASH_RADIUS + 1.0f, FX_RANGE);
        SkybornFxPayload.send(level, SkybornFxPayload.SHAKE, ground, 0.7f, FX_RANGE);
        for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(SMASH_RADIUS))) {
            if (near == target || near == player || near.isSpectator() || player.isAlliedTo(near)
                    || (near instanceof ArmorStand stand && stand.isMarker())
                    || (near instanceof TamableAnimal pet && pet.isTame() && player.getUUID().equals(pet.getOwnerUUID()))) {
                continue;
            }
            Vec3 offset = near.position().subtract(target.position());
            double power = (SMASH_RADIUS - offset.length()) * 0.7
                    * (1.0 - near.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
            if (power > 0.0) {
                Vec3 push = offset.normalize().scale(power);
                near.push(push.x, 0.7, push.z);
                if (near instanceof ServerPlayer nearPlayer) {
                    nearPlayer.connection.send(new ClientboundSetEntityMotionPacket(nearPlayer));
                }
            }
        }
    }

    // Move o alvo (no jogador, o próprio cliente precisa saber: hurtMarked)
    private static void push(LivingEntity target, Vec3 velocity) {
        target.setDeltaMovement(velocity);
        target.hurtMarked = true;
    }

    private static void setPhase(Lance lance, Phase phase) {
        lance.phase = phase;
        lance.phaseTicks = 0;
    }

    // A corrente acabou (de qualquer jeito): a lança some e a recarga começa
    private static void end(ServerPlayer player, Lance lance, int cooldownTicks) {
        LANCES.remove(player.getUUID());
        Skyborn.setGlow(player, GLOW, false);
        if (lance.entity != null) {
            lance.entity.discard();
        }
        player.setData(SkybornRegistry.LANCE_COOLDOWN_END, player.level().getGameTime() + cooldownTicks);
        COOLDOWN_PHASE.put(player.getUUID(), cooldownTicks);
    }

    // O relógio acima da fome: com a corrente presa, o tempo dela em laranja; depois, a recarga em cinza
    @SubscribeEvent
    public static void onClockTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean skyborn = Skyborn.isSkyborn(player);
        Lance lance = LANCES.get(player.getUUID());
        long activeEnd = lance != null && lance.target != null ? lance.latchedAt + LATCHED_TICKS : 0L;
        long cooldownEnd = 0L;
        if (skyborn) {
            SkillClocks.clampStoredTime(player, SkybornRegistry.LANCE_COOLDOWN_END, COOLDOWN_TICKS);
            cooldownEnd = player.getData(SkybornRegistry.LANCE_COOLDOWN_END);
        }
        SkillClocks.sync(player, SkillClock.DREAM_LANCE, skyborn, activeEnd, LATCHED_TICKS, 0L, 0, cooldownEnd,
                COOLDOWN_PHASE.getOrDefault(player.getUUID(), COOLDOWN_TICKS));
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Lance lance = LANCES.get(player.getUUID());
            if (lance != null) {
                end(player, lance, lance.target != null ? COOLDOWN_TICKS : MISS_COOLDOWN_TICKS);
            }
            COOLDOWN_PHASE.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        LANCES.clear();
        COOLDOWN_PHASE.clear();
    }
}
