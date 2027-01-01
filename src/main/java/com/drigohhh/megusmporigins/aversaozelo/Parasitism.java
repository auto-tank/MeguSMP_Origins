package com.drigohhh.megusmporigins.aversaozelo;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.aversaozelo.ParasiteShardEntity;
import com.drigohhh.megusmporigins.imunidade.MagicAssimilation;
import com.drigohhh.megusmporigins.network.ParasiteTrackerPayload;
import com.drigohhh.megusmporigins.registry.aversaozelo.AversaoZeloRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.PrivateGlowTracker;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Parasitismo (4ª tecla do Aversão e Zelo Evoluído, a Apatia; /megusmp_origins_parasitism): um pedaço da corrente
// Apatia (ParasiteShardEntity) é lançado no jogador na mira, a até 32 blocos, e o persegue. Quem tem a origem Aversão e
// Zelo nunca é infectado. Até 3 infectados diretos ao mesmo tempo (as variantes não contam); recarga de 45s.
// A infecção direta:
// - incubação de 10 a 30s sem sintomas; cada fase dura de 1min30 a 2min; a Fase 3 fica até a cura;
// - Fase 1: Fraqueza I, fome x1,2, tosse (1/3 de chance a cada 20s);
// - Fase 2: Fraqueza II, fome x1,5, alucinações no infectado (ParasitismClient) e contágio: quem levar ou der um golpe
//   corpo a corpo nele, ou ficar a até 5 blocos dele por 5s seguidos, pega a variante (todos, inclusive aliados, menos
//   quem tem a origem). O dano que ele toma enche os corações roubados do hospedeiro (x1);
// - Fase 3: Fraqueza III, fome x1,7, tosse 1/2 a cada 20s, cura pela metade, 1/5 da vida máxima a menos, 1/8 de
//   chance a cada 10s de levar 1,5 coração que atravessa a armadura, e no cliente dele os nomes somem e as skins dos
//   outros jogadores se embaralham (ParasitismClient).
// A variante: a Fase 2 sem a fome, com Fraqueza I e sem contágio; o dano enche o hospedeiro pela metade. Dura até a cura.
// Cura: comer uma maçã dourada (ou encantada) e uma cenoura dourada, a segunda até 10s depois da primeira. A morte
// também limpa o corpo.
// O hospedeiro vê os infectados brilhando através das paredes, só para ele (verde nas Fases 1-2, vermelho na 3, cinza
// nas variantes), e a lista deles no canto da tela (ParasiteTrackerPayload). Enquanto houver alguém infectado por ele,
// a sede de sangue da Aversão não avança (StoredHearts).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Parasitism {
    public static final int STATE_VARIANT = 4;
    private static final double RANGE = 32.0;
    private static final int MAX_HOSTED = 3;
    private static final int COOLDOWN_TICKS = 45 * 20;
    private static final int INCUBATION_MIN = 10 * 20;
    private static final int INCUBATION_MAX = 30 * 20;
    private static final int PHASE_MIN = 90 * 20;
    private static final int PHASE_MAX = 120 * 20;
    private static final int COUGH_INTERVAL = 20 * 20;
    private static final int HARM_INTERVAL = 10 * 20;
    private static final float HARM_DAMAGE = 3.0f;
    private static final int CURE_WINDOW = 10 * 20;
    private static final double SPREAD_RADIUS = 5.0;
    private static final int SPREAD_SECONDS = 5;
    private static final int EFFECT_TICKS = 40;
    private static final int TRACKER_INTERVAL = 10;
    private static final ResourceLocation STATE_ID = id("parasite_state");
    private static final ResourceLocation HEALTH_ID = id("parasite_health");
    private static final double PHASE3_HEALTH = -0.2;

    // Os brilhos que só o hospedeiro vê, um por cor
    private static final PrivateGlowTracker EARLY = new PrivateGlowTracker("megusmp_origins_parasite_early", ChatFormatting.GREEN);
    private static final PrivateGlowTracker LATE = new PrivateGlowTracker("megusmp_origins_parasite_late", ChatFormatting.RED);
    private static final PrivateGlowTracker VARIANT = new PrivateGlowTracker("megusmp_origins_parasite_variant", ChatFormatting.GRAY);

    // Só no servidor: a exaustão do último tick de cada infectado (para multiplicar a fome), há quantos segundos
    // seguidos cada um está perto de um infectado que contagia, e quantos infectados online cada hospedeiro tem
    private static final Map<UUID, Float> LAST_EXHAUSTION = new HashMap<>();
    private static final Map<UUID, Integer> NEAR_SECONDS = new HashMap<>();
    private static final Map<UUID, Integer> ACTIVE_BY_HOST = new HashMap<>();

    private Parasitism() {}

    // ===== API =====

    // O Aversão e Zelo Evoluído (a Assimilação de Magias é a passiva do tier 1)
    public static boolean isEvolved(Player player) {
        return AversionZeal.isAversaoZelo(player) && MagicAssimilation.assimilates(player);
    }

    @Nullable
    private static CompoundTag data(ServerPlayer player) {
        CompoundTag tag = player.getData(AversaoZeloRegistry.PARASITE_DATA);
        return tag.hasUUID("Host") ? tag : null;
    }

    public static boolean isInfected(ServerPlayer player) {
        return data(player) != null;
    }

    // Enquanto houver alguém infectado por ele online, a sede não avança
    public static boolean hasActiveInfected(ServerPlayer host) {
        return ACTIVE_BY_HOST.getOrDefault(host.getUUID(), 0) > 0;
    }

    private static boolean canBeInfected(ServerPlayer player) {
        return !AversionZeal.isAversaoZelo(player) && !player.isSpectator() && !player.isCreative() && player.isAlive()
                && !isInfected(player);
    }

    // O estado visto pelos clientes: 0 incubando (ou nada), 1 a 3 as fases, 4 a variante
    private static int state(CompoundTag tag) {
        int phase = tag.getInt("Phase");
        if (tag.getBoolean("Variant")) {
            return phase > 0 ? STATE_VARIANT : 0;
        }
        return phase;
    }

    // ===== A tecla =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_parasitism")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    launch(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void launch(ServerPlayer host) {
        if (!isEvolved(host) || !SkillClocks.freshPress(host, SkillClock.PARASITISM)) {
            return;
        }
        SkillClocks.clampStoredTime(host, AversaoZeloRegistry.PARASITISM_USED, 0L);
        if (SkillClocks.refuseIfCooling(host, host.getData(AversaoZeloRegistry.PARASITISM_USED), COOLDOWN_TICKS,
                "Parasitismo")) {
            return;
        }
        if (hosted(host).size() >= MAX_HOSTED) {
            host.displayClientMessage(Component.literal("A Apatia já está em " + MAX_HOSTED + " corpos")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        ServerPlayer target = aimedPlayer(host);
        if (target == null) {
            host.displayClientMessage(Component.literal("Nenhum jogador na mira").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (AversionZeal.isAversaoZelo(target)) {
            host.displayClientMessage(Component.literal("A Apatia não entra em quem a carrega").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (isInfected(target)) {
            host.displayClientMessage(Component.literal("Esse corpo já está parasitado").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        host.setData(AversaoZeloRegistry.PARASITISM_USED, host.level().getGameTime());
        ParasiteShardEntity shard = new ParasiteShardEntity(host, target);
        Vec3 look = host.getLookAngle();
        shard.setPos(host.getX() + look.x * 0.5, host.getEyeY() - 0.2, host.getZ() + look.z * 0.5);
        shard.setDeltaMovement(look.scale(1.1));
        host.serverLevel().addFreshEntity(shard);
        host.level().playSound(null, host.getX(), host.getY(), host.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS,
                1.0f, 0.6f);
        host.level().playSound(null, host.getX(), host.getY(), host.getZ(), SoundEvents.SILVERFISH_AMBIENT,
                SoundSource.PLAYERS, 0.8f, 0.7f);
    }

    // O primeiro jogador na mira, a até 32 blocos, sem atravessar blocos
    @Nullable
    private static ServerPlayer aimedPlayer(ServerPlayer host) {
        Vec3 eye = host.getEyePosition();
        Vec3 look = host.getViewVector(1.0f);
        Vec3 end = eye.add(look.scale(RANGE));
        HitResult block = host.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, host));
        if (block.getType() != HitResult.Type.MISS) {
            end = block.getLocation();
        }
        AABB area = host.getBoundingBox().expandTowards(look.scale(RANGE)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(host, eye, end, area,
                entity -> entity instanceof ServerPlayer p && p != host && p.isAlive() && !p.isSpectator(),
                eye.distanceToSqr(end));
        return hit != null && hit.getEntity() instanceof ServerPlayer player ? player : null;
    }

    // Quem ele infectou diretamente e ainda está infectado (os offline continuam contando)
    private static List<UUID> hosted(ServerPlayer host) {
        MinecraftServer server = host.server;
        List<UUID> kept = new ArrayList<>();
        for (UUID id : host.getData(AversaoZeloRegistry.PARASITE_HOSTED)) {
            ServerPlayer infected = server.getPlayerList().getPlayer(id);
            if (infected == null) {
                kept.add(id);
                continue;
            }
            CompoundTag tag = data(infected);
            if (tag != null && !tag.getBoolean("Variant") && host.getUUID().equals(tag.getUUID("Host"))) {
                kept.add(id);
            }
        }
        if (kept.size() != host.getData(AversaoZeloRegistry.PARASITE_HOSTED).size()) {
            host.setData(AversaoZeloRegistry.PARASITE_HOSTED, List.copyOf(kept));
        }
        return kept;
    }

    // O pedaço acertou
    public static void onShardHit(ServerPlayer host, ServerPlayer victim) {
        if (!canBeInfected(victim) || hosted(host).size() >= MAX_HOSTED) {
            return;
        }
        infect(victim, host.getUUID(), false);
        List<UUID> list = new ArrayList<>(hosted(host));
        list.add(victim.getUUID());
        host.setData(AversaoZeloRegistry.PARASITE_HOSTED, List.copyOf(list));
        host.displayClientMessage(Component.literal("A Apatia entrou em " + victim.getGameProfile().getName())
                .withStyle(ChatFormatting.DARK_GREEN), true);
        victim.level().playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.CHAIN_HIT,
                SoundSource.PLAYERS, 1.0f, 0.7f);
    }

    private static void infect(ServerPlayer victim, UUID host, boolean variant) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Host", host);
        tag.putBoolean("Variant", variant);
        tag.putInt("Phase", 0);
        long now = victim.level().getGameTime();
        tag.putLong("Next", now + Mth.nextInt(victim.getRandom(), INCUBATION_MIN, INCUBATION_MAX));
        tag.putLong("Cough", now + COUGH_INTERVAL);
        tag.putLong("Harm", now + HARM_INTERVAL);
        victim.setData(AversaoZeloRegistry.PARASITE_DATA, tag);
        applyState(victim, tag);
    }

    private static void cure(ServerPlayer player, boolean message) {
        if (data(player) == null) {
            return;
        }
        player.setData(AversaoZeloRegistry.PARASITE_DATA, new CompoundTag());
        setModifier(player, AversaoZeloRegistry.PARASITE_STATE, STATE_ID, 0);
        removeHealthPenalty(player);
        LAST_EXHAUSTION.remove(player.getUUID());
        if (message) {
            player.displayClientMessage(Component.literal("Algo saiu do seu corpo").withStyle(ChatFormatting.GREEN), true);
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_BREAK,
                    SoundSource.PLAYERS, 1.0f, 0.8f);
        }
    }

    // O atributo visto pelos clientes e a vida máxima da Fase 3
    private static void applyState(ServerPlayer player, CompoundTag tag) {
        int state = state(tag);
        setModifier(player, AversaoZeloRegistry.PARASITE_STATE, STATE_ID, state);
        if (state == 3) {
            AttributeInstance health = player.getAttribute(Attributes.MAX_HEALTH);
            if (health != null && health.getModifier(HEALTH_ID) == null) {
                health.addTransientModifier(new AttributeModifier(HEALTH_ID, PHASE3_HEALTH,
                        AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
        } else {
            removeHealthPenalty(player);
        }
    }

    private static void removeHealthPenalty(ServerPlayer player) {
        AttributeInstance health = player.getAttribute(Attributes.MAX_HEALTH);
        if (health != null) {
            health.removeModifier(HEALTH_ID);
        }
    }

    // ===== A cada tick =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        CompoundTag tag = data(player);
        if (tag == null) {
            return;
        }
        int state = state(tag);
        multiplyHunger(player, hungerMultiplier(state));
        if (player.tickCount % 20 != 0 || !player.isAlive()) {
            return;
        }
        long now = player.level().getGameTime();
        // As fases
        int phase = tag.getInt("Phase");
        long next = tag.getLong("Next");
        if (next > 0 && now >= next) {
            boolean variant = tag.getBoolean("Variant");
            phase++;
            tag.putInt("Phase", phase);
            tag.putLong("Next", variant || phase >= 3 ? 0L : now + Mth.nextInt(player.getRandom(), PHASE_MIN, PHASE_MAX));
            player.setData(AversaoZeloRegistry.PARASITE_DATA, tag);
            applyState(player, tag);
            state = state(tag);
        }
        if (state == 0) {
            return;
        }
        // Fraqueza I, II ou III (a variante, I)
        int weakness = state == STATE_VARIANT ? 0 : state - 1;
        player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, EFFECT_TICKS, weakness, false, false, true));
        RandomSource random = player.getRandom();
        // A tosse
        if (now >= tag.getLong("Cough")) {
            tag.putLong("Cough", now + COUGH_INTERVAL);
            player.setData(AversaoZeloRegistry.PARASITE_DATA, tag);
            if (random.nextInt(state == 3 ? 2 : 3) == 0) {
                cough(player);
            }
        }
        // O dano da Fase 3
        if (state == 3 && now >= tag.getLong("Harm")) {
            tag.putLong("Harm", now + HARM_INTERVAL);
            player.setData(AversaoZeloRegistry.PARASITE_DATA, tag);
            if (random.nextInt(8) == 0) {
                player.hurt(new DamageSource(player.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                        .getHolderOrThrow(AversaoZeloRegistry.PARASITE)), HARM_DAMAGE);
            }
        }
    }

    private static float hungerMultiplier(int state) {
        return switch (state) {
            case 1 -> 1.2f;
            case 2 -> 1.5f;
            case 3 -> 1.7f;
            default -> 1.0f;
        };
    }

    // A fome a mais: a exaustão que o jogador acumulou neste tick, multiplicada (a que volta a 0 ao passar de 4 também
    // conta)
    private static void multiplyHunger(ServerPlayer player, float multiplier) {
        FoodData food = player.getFoodData();
        float now = food.getExhaustionLevel();
        Float last = LAST_EXHAUSTION.get(player.getUUID());
        if (last != null && multiplier > 1.0f) {
            float delta = now >= last ? now - last : now + 4.0f - last;
            if (delta > 0.0f && delta < 4.0f) {
                food.addExhaustion(delta * (multiplier - 1.0f));
            }
        }
        LAST_EXHAUSTION.put(player.getUUID(), food.getExhaustionLevel());
    }

    private static void cough(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 mouth = player.getEyePosition().add(player.getLookAngle().scale(0.4));
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PANDA_SNEEZE, SoundSource.PLAYERS,
                1.0f, 0.55f);
        level.sendParticles(ParticleTypes.SNEEZE, mouth.x, mouth.y, mouth.z, 6, 0.1, 0.05, 0.1, 0.02);
        level.sendParticles(ParticleTypes.SQUID_INK, mouth.x, mouth.y, mouth.z, 2, 0.05, 0.05, 0.05, 0.01);
    }

    // ===== Contágio, a fome da Aversão e o brilho do hospedeiro =====

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        long tick = server.getTickCount();
        if (tick % 20 == 0) {
            spreadByAir(server);
        }
        if (tick % TRACKER_INTERVAL == 0) {
            track(server);
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            long now = player.level().getGameTime();
            EARLY.tick(player, now);
            LATE.tick(player, now);
            VARIANT.tick(player, now);
        }
    }

    // Infectado direto da Fase 2 em diante: contagia
    private static boolean spreads(ServerPlayer player) {
        CompoundTag tag = data(player);
        return tag != null && !tag.getBoolean("Variant") && tag.getInt("Phase") >= 2;
    }

    // Quem fica a até 5 blocos de quem contagia por 5s seguidos pega a variante
    private static void spreadByAir(MinecraftServer server) {
        Map<UUID, Integer> near = new HashMap<>();
        for (ServerLevel level : server.getAllLevels()) {
            List<ServerPlayer> spreaders = new ArrayList<>();
            for (ServerPlayer player : level.players()) {
                if (spreads(player)) {
                    spreaders.add(player);
                }
            }
            if (spreaders.isEmpty()) {
                continue;
            }
            for (ServerPlayer player : level.players()) {
                if (!canBeInfected(player)) {
                    continue;
                }
                for (ServerPlayer spreader : spreaders) {
                    if (spreader != player && spreader.distanceToSqr(player) <= SPREAD_RADIUS * SPREAD_RADIUS) {
                        int seconds = NEAR_SECONDS.getOrDefault(player.getUUID(), 0) + 1;
                        if (seconds >= SPREAD_SECONDS) {
                            catchVariant(player, spreader);
                        } else {
                            near.put(player.getUUID(), seconds);
                        }
                        break;
                    }
                }
            }
        }
        NEAR_SECONDS.clear();
        NEAR_SECONDS.putAll(near);
    }

    private static void catchVariant(ServerPlayer player, ServerPlayer spreader) {
        CompoundTag source = data(spreader);
        if (source == null || !canBeInfected(player)) {
            return;
        }
        infect(player, source.getUUID("Host"), true);
    }

    // Contato: um golpe corpo a corpo entre um infectado que contagia e alguém que pode pegar, em qualquer direção. E o
    // dano que um infectado toma enche os corações roubados do hospedeiro
    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer victim)) {
            return;
        }
        DamageSource source = event.getSource();
        if (source.getEntity() instanceof ServerPlayer attacker && source.getDirectEntity() == attacker && attacker != victim) {
            if (spreads(attacker) && canBeInfected(victim)) {
                catchVariant(victim, attacker);
            } else if (spreads(victim) && canBeInfected(attacker)) {
                catchVariant(attacker, victim);
            }
        }
        CompoundTag tag = data(victim);
        if (tag == null) {
            return;
        }
        int state = state(tag);
        if (state < 2) {
            return;
        }
        ServerPlayer host = victim.server.getPlayerList().getPlayer(tag.getUUID("Host"));
        float dealt = event.getNewDamage() + event.getReduction(DamageContainer.Reduction.ABSORPTION);
        if (host == null || dealt <= 0.0f || source.getEntity() == host || !AversionZeal.isAversaoZelo(host)) {
            return;
        }
        StoredHearts.add(host, dealt * (state == STATE_VARIANT ? 0.5 : 1.0));
    }

    // Fase 3: a cura vem pela metade
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHeal(LivingHealEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CompoundTag tag = data(player);
            if (tag != null && state(tag) == 3) {
                event.setAmount(event.getAmount() * 0.5f);
            }
        }
    }

    // O brilho (só para o hospedeiro) e a lista no canto da tela dele; também a conta de quem está infectado por ele
    private static void track(MinecraftServer server) {
        Map<UUID, List<ServerPlayer>> byHost = new HashMap<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            CompoundTag tag = data(player);
            if (tag != null) {
                byHost.computeIfAbsent(tag.getUUID("Host"), id -> new ArrayList<>()).add(player);
            }
        }
        ACTIVE_BY_HOST.clear();
        for (ServerPlayer host : server.getPlayerList().getPlayers()) {
            List<ServerPlayer> infected = byHost.getOrDefault(host.getUUID(), List.of());
            ACTIVE_BY_HOST.put(host.getUUID(), infected.size());
            if (!isEvolved(host)) {
                EARLY.show(host, List.of());
                LATE.show(host, List.of());
                VARIANT.show(host, List.of());
                continue;
            }
            List<Entity> early = new ArrayList<>();
            List<Entity> late = new ArrayList<>();
            List<Entity> variants = new ArrayList<>();
            List<ParasiteTrackerPayload.Entry> entries = new ArrayList<>();
            int variantCount = 0;
            for (ServerPlayer player : infected) {
                CompoundTag tag = data(player);
                int state = state(tag);
                boolean sameLevel = player.level() == host.level();
                if (tag.getBoolean("Variant")) {
                    variantCount++;
                    if (sameLevel) {
                        variants.add(player);
                    }
                    continue;
                }
                if (sameLevel) {
                    (state == 3 ? late : early).add(player);
                }
                int distance = sameLevel ? (int) Math.sqrt(player.distanceToSqr(host)) : -1;
                float yaw = (float) (Mth.atan2(player.getZ() - host.getZ(), player.getX() - host.getX()) * Mth.RAD_TO_DEG) - 90.0f;
                entries.add(new ParasiteTrackerPayload.Entry(player.getGameProfile().getName(), (byte) state, distance, yaw));
            }
            EARLY.show(host, early);
            LATE.show(host, late);
            VARIANT.show(host, variants);
            ParasiteTrackerPayload.send(host, entries, variantCount);
        }
    }

    // ===== A cura =====

    @SubscribeEvent
    public static void onEat(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        CompoundTag tag = data(player);
        if (tag == null) {
            return;
        }
        ItemStack eaten = event.getItem();
        long now = player.level().getGameTime();
        String key;
        String other;
        if (eaten.is(Items.GOLDEN_APPLE) || eaten.is(Items.ENCHANTED_GOLDEN_APPLE)) {
            key = "Apple";
            other = "Carrot";
        } else if (eaten.is(Items.GOLDEN_CARROT)) {
            key = "Carrot";
            other = "Apple";
        } else {
            return;
        }
        long otherAt = tag.getLong(other);
        if (otherAt > 0 && now - otherAt <= CURE_WINDOW) {
            cure(player, true);
            return;
        }
        tag.putLong(key, now);
        player.setData(AversaoZeloRegistry.PARASITE_DATA, tag);
    }

    // ===== Morte, entrada e saída =====

    // O corpo novo vem limpo
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            cure(player, false);
        }
    }

    // Os modificadores são temporários: no login o estado salvo é refeito
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CompoundTag tag = data(player);
            if (tag != null) {
                applyState(player, tag);
            }
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        LAST_EXHAUSTION.remove(id);
        NEAR_SECONDS.remove(id);
        EARLY.forget(id);
        LATE.forget(id);
        VARIANT.forget(id);
        ParasiteTrackerPayload.forget(id);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        LAST_EXHAUSTION.clear();
        NEAR_SECONDS.clear();
        ACTIVE_BY_HOST.clear();
    }

    // ===== O relógio =====

    @SubscribeEvent
    public static void onClockTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        long used = player.getData(AversaoZeloRegistry.PARASITISM_USED);
        SkillClocks.sync(player, SkillClock.PARASITISM, isEvolved(player), 0L, 0, 0L, 0,
                used == 0L ? 0L : used + COOLDOWN_TICKS, COOLDOWN_TICKS);
    }

    // ===== Modificadores =====

    private static void setModifier(ServerPlayer player, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute,
                                    ResourceLocation id, double amount) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        if (amount == 0) {
            instance.removeModifier(id);
        } else {
            instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_VALUE));
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, path);
    }
}
