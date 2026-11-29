package com.drigohhh.drismp.particula;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.compat.PlayerReviveCompat;
import com.drigohhh.drismp.entity.particula.RepatriationBodyEntity;
import com.drigohhh.drismp.phantomfantasia.Psychosis;
import com.drigohhh.drismp.registry.particula.ParticulaRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Repatriação (passiva da Partícula de Deus): no golpe que o mataria (antes de o PlayerRevive deixá-lo caído), ele vai
// para a praia dos mortos (TheSeam, embaixo d'água, na dimensão dos backrooms; lá ele respira à vontade e tem Visão
// Noturna) e tem 30s para achar uma réplica do próprio corpo, escondida até 100 blocos para cada lado da chegada (em X e
// em Z) e até 15 acima dela, sempre num lugar onde ela cabe inteira, sem entrar em bloco nenhum (só ele a vê; o contorno
// brilhante da flecha espectral e uma coluna de faíscas brancas e bolhas subindo a denunciam), e clicar nela com o botão
// direito.
// Lá a fome fica cheia (para nadar correndo) e, na volta, é devolvida como estava.
// - Achou: volta para onde o corpo ficou, com o efeito do totem da imortalidade (1 de vida, Regeneração II por 45s,
//   Absorção II por 5s e Resistência ao Fogo por 40s, com as partículas e o som do totem, mas sem o totem girando na
//   tela). Recarga de 5 minutos a partir daí:
//   nesse tempo ele morre normalmente (inclusive caindo pelo PlayerRevive).
// - Não achou a tempo, saiu do jogo ou o servidor caiu: volta para onde o corpo ficou e morre de vez ali, sem cair pelo
//   PlayerRevive (os itens ficam ali, no Overworld).
// - Enquanto isso, o corpo fica no mundo, parado, como um fantasma cinza translúcido pingando piche
//   (RepatriationBodyEntity). Na praia valem as regras dos backrooms (Psychosis): nada machuca (nem afogar), nada se
//   quebra nem se usa; quem cai no vazio volta para a chegada da praia.
// - O vazio e o /kill (dano que ignora invulnerabilidade) matam direto, sem Repatriação.
@EventBusSubscriber(modid = DriSMP.MODID)
public final class Repatriation {
    private static final int DURATION_TICKS = 30 * 20;
    private static final int COOLDOWN_TICKS = 5 * 60 * 20;
    // A réplica fica até 100 blocos para cada lado da chegada (em X e em Z), mas não colada nela, num chão entre a altura
    // da chegada e 15 blocos acima
    private static final int SEARCH_HALF = 100;
    private static final int MIN_DISTANCE = 12;
    private static final int MAX_RISE = 15;
    private static final int PLACE_ATTEMPTS = 60;
    // A folga em volta do corpo da réplica, para os braços e a cabeça não entrarem num bloco do lado
    private static final double BODY_MARGIN = 0.1;
    private static final int TICKET_REFRESH_TICKS = 20;
    private static final int MAX_FOOD = 20;
    private static final double VOID_MARGIN = 8.0;
    // O totem da imortalidade
    private static final int TOTEM_REGENERATION_TICKS = 45 * 20;
    private static final int TOTEM_ABSORPTION_TICKS = 5 * 20;
    private static final int TOTEM_FIRE_RESISTANCE_TICKS = 40 * 20;
    private static final int TOTEM_PARTICLES = 120;
    // Salvo no jogador: para onde ele volta (sobrevive a sair do jogo e ao servidor cair)
    private static final String DATA_TAG = "drismp_repatriation";

    private record Trip(UUID body, UUID replica, long endsAt, DamageSource source) {}

    // Só no servidor: quem acabou de "morrer" e vai para a praia no próximo tick (fora do dano), quem está na praia
    // agora e quem está morrendo de vez por ter falhado (essa morte não é desviada)
    private static final Map<UUID, DamageSource> PENDING = new HashMap<>();
    private static final Map<UUID, Trip> TRIPS = new HashMap<>();
    private static final Set<UUID> FAILING = new HashSet<>();

    private Repatriation() {}

    public static boolean isRepatriating(Player player) {
        return PENDING.containsKey(player.getUUID()) || TRIPS.containsKey(player.getUUID());
    }

    // Os corpos somem sozinhos quando a Repatriação do dono acaba
    public static boolean isActiveBody(RepatriationBodyEntity body) {
        UUID owner = body.getOwnerUUID();
        Trip trip = owner == null ? null : TRIPS.get(owner);
        return trip != null && (trip.body().equals(body.getUUID()) || trip.replica().equals(body.getUUID()));
    }

    // ===== O golpe que mataria =====

    // HIGHEST: antes do PlayerRevive (registrado depois) deixá-lo caído
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || FAILING.contains(player.getUUID())) {
            return;
        }
        UUID id = player.getUUID();
        // Na praia ninguém morre: o /kill só faz falhar (no próximo tick, fora do dano)
        if (TRIPS.containsKey(id) || PENDING.containsKey(id)) {
            event.setCanceled(true);
            player.setHealth(1.0f);
            Trip trip = TRIPS.get(id);
            if (trip != null) {
                TRIPS.put(id, new Trip(trip.body(), trip.replica(), 0, trip.source()));
            }
            return;
        }
        DamageSource source = event.getSource();
        if (!TarStock.isParticula(player) || player.isSpectator() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || source.is(PlayerReviveCompat.BLED_TO_DEATH) || Psychosis.isInPsychosis(player)
                || player.getData(ParticulaRegistry.REPATRIATION_COOLDOWN_END) > player.level().getGameTime()
                || player.server.getLevel(Psychosis.LEVEL) == null) {
            return;
        }
        event.setCanceled(true);
        player.setHealth(1.0f);
        PENDING.put(id, source);
    }

    // Do golpe até a praia (menos de um tick), nada mais o machuca
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && PENDING.containsKey(player.getUUID())) {
            event.setCanceled(true);
        }
    }

    // ===== A ida =====

    private static void start(ServerPlayer player, DamageSource source) {
        MinecraftServer server = player.server;
        ServerLevel seam = server.getLevel(Psychosis.LEVEL);
        if (seam == null) {
            return;
        }
        player.closeContainer();
        player.stopRiding();
        player.stopFallFlying();
        if (player.isSleeping()) {
            player.stopSleeping();
        }
        player.clearFire();
        player.setHealth(1.0f);
        // Respiração infinita e Visão Noturna na praia (sem ícone nem partículas); somem na volta (o totem limpa os
        // efeitos) ou na morte. A Visão Noturna dura bem mais que a viagem: nos últimos 10s dela a tela piscaria
        player.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, DURATION_TICKS + 2 * 20, 0, false, false, false));
        player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, DURATION_TICKS + 15 * 20, 0, false, false, false));
        TarDomain.interrupt(player);

        ServerLevel from = player.serverLevel();
        RepatriationBodyEntity body = RepatriationBodyEntity.create(player, from, false);
        from.addFreshEntity(body);
        keepLoaded(from, body.blockPosition());

        CompoundTag data = new CompoundTag();
        data.putString("Dimension", from.dimension().location().toString());
        data.putDouble("X", player.getX());
        data.putDouble("Y", player.getY());
        data.putDouble("Z", player.getZ());
        data.putFloat("YRot", player.getYRot());
        data.putFloat("XRot", player.getXRot());
        // A fome de agora: na praia ela fica cheia (para nadar correndo) e na volta é devolvida como estava
        data.putInt("Food", player.getFoodData().getFoodLevel());
        data.putFloat("Saturation", player.getFoodData().getSaturationLevel());
        player.getPersistentData().put(DATA_TAG, data);

        Vec3 arrival = Psychosis.findArrival(seam, TheSeam.ARRIVAL_X, TheSeam.ARRIVAL_Z);
        teleport(player, seam, arrival, player.getYRot(), 0);
        Vec3 spot = replicaSpot(seam, arrival);
        RepatriationBodyEntity replica = RepatriationBodyEntity.create(player, seam, true);
        replica.moveTo(spot.x, spot.y, spot.z, replica.getYRot(), 0);
        // O contorno da flecha espectral: só o dono a vê (ver RepatriationBodyEntity), então só ele vê o contorno
        replica.setGlowingTag(true);
        seam.addFreshEntity(replica);

        TRIPS.put(player.getUUID(), new Trip(body.getUUID(), replica.getUUID(), server.overworld().getGameTime() + DURATION_TICKS, source));
        seam.playSound(null, arrival.x, arrival.y, arrival.z, SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.PLAYERS, 0.6f, 0.6f);
        player.displayClientMessage(Component.literal("Repatriação: encontre seu corpo na praia dos mortos")
                .withStyle(ChatFormatting.DARK_GRAY), false);
    }

    // Um chão sorteado em volta da chegada, longe dela, entre a altura dela e 15 blocos acima (numa coluna com vários
    // chãos nessa faixa, um deles ao acaso), onde o corpo inteiro cabe. Sem chão assim, um lugar livre qualquer nessa
    // faixa (a réplica flutua); sem nem isso, a própria chegada
    private static Vec3 replicaSpot(ServerLevel seam, Vec3 arrival) {
        RandomSource random = seam.getRandom();
        int baseY = Mth.floor(arrival.y);
        for (int i = 0; i < PLACE_ATTEMPTS; i++) {
            int dx = random.nextIntBetweenInclusive(-SEARCH_HALF, SEARCH_HALF);
            int dz = random.nextIntBetweenInclusive(-SEARCH_HALF, SEARCH_HALF);
            if (Math.abs(dx) < MIN_DISTANCE && Math.abs(dz) < MIN_DISTANCE) {
                continue;
            }
            List<Vec3> floors = floors(seam, TheSeam.ARRIVAL_X + dx, TheSeam.ARRIVAL_Z + dz, baseY);
            if (!floors.isEmpty()) {
                return floors.get(random.nextInt(floors.size()));
            }
        }
        for (int i = 0; i < PLACE_ATTEMPTS; i++) {
            int dx = random.nextIntBetweenInclusive(MIN_DISTANCE, SEARCH_HALF) * (random.nextBoolean() ? 1 : -1);
            int dz = random.nextIntBetweenInclusive(-SEARCH_HALF, SEARCH_HALF);
            Vec3 spot = new Vec3(TheSeam.ARRIVAL_X + dx + 0.5, baseY + random.nextInt(MAX_RISE + 1), TheSeam.ARRIVAL_Z + dz + 0.5);
            if (bodyFits(seam, spot)) {
                return spot;
            }
        }
        return arrival;
    }

    // Os chãos da coluna entre baseY e 15 blocos acima: um bloco com colisão e, em cima dele, espaço para o corpo inteiro
    private static List<Vec3> floors(ServerLevel level, int x, int z, int baseY) {
        List<Vec3> floors = new ArrayList<>();
        for (int y = baseY; y <= baseY + MAX_RISE; y++) {
            BlockPos floor = new BlockPos(x, y - 1, z);
            VoxelShape shape = level.getBlockState(floor).getCollisionShape(level, floor);
            if (shape.isEmpty()) {
                continue;
            }
            Vec3 spot = new Vec3(x + 0.5, floor.getY() + shape.max(Direction.Axis.Y), z + 0.5);
            if (bodyFits(level, spot)) {
                floors.add(spot);
            }
        }
        return floors;
    }

    // O corpo (do tamanho de um jogador, com uma folga dos lados e em cima) não encosta em nenhum bloco nem fica em lava:
    // pode estar na água e em plantas sem colisão, como algas
    private static boolean bodyFits(ServerLevel level, Vec3 feet) {
        AABB body = ParticulaRegistry.REPATRIATION_BODY.get().getDimensions().makeBoundingBox(feet);
        AABB room = new AABB(body.minX - BODY_MARGIN, body.minY + 0.01, body.minZ - BODY_MARGIN,
                body.maxX + BODY_MARGIN, body.maxY + BODY_MARGIN, body.maxZ + BODY_MARGIN);
        return level.noCollision(room) && level.getBlockStates(room)
                .noneMatch(state -> state.canOcclude() || state.getFluidState().is(FluidTags.LAVA));
    }

    // O chunk do corpo fica carregado enquanto ele está fora (como no Mindless Dungeon)
    private static void keepLoaded(ServerLevel level, BlockPos pos) {
        level.getChunkSource().addRegionTicket(TicketType.PORTAL, new ChunkPos(pos), 1, pos);
    }

    private static void teleport(ServerPlayer player, ServerLevel level, Vec3 pos, float yRot, float xRot) {
        player.teleportTo(level, pos.x, pos.y, pos.z, yRot, xRot);
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;
        player.resetFallDistance();
    }

    // ===== O tempo na praia =====

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (PENDING.isEmpty() && TRIPS.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        for (Map.Entry<UUID, DamageSource> entry : List.copyOf(PENDING.entrySet())) {
            PENDING.remove(entry.getKey());
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player != null) {
                start(player, entry.getValue());
            }
        }
        long now = server.overworld().getGameTime();
        for (Map.Entry<UUID, Trip> entry : List.copyOf(TRIPS.entrySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            Trip trip = entry.getValue();
            if (player == null) {
                TRIPS.remove(entry.getKey());
                continue;
            }
            if (now >= trip.endsAt() || !Psychosis.isBackrooms(player.level())) {
                fail(player);
                continue;
            }
            keepFed(player);
            if (now % TICKET_REFRESH_TICKS == 0) {
                RepatriationBodyEntity body = body(server, player, trip);
                if (body != null) {
                    keepLoaded((ServerLevel) body.level(), body.blockPosition());
                }
                long seconds = (trip.endsAt() - now + 19) / 20;
                player.displayClientMessage(Component.literal("Repatriação: " + seconds + "s")
                        .withStyle(seconds <= 5 ? ChatFormatting.RED : ChatFormatting.DARK_GRAY), true);
            }
        }
    }

    // Saturação infinita na praia: a fome fica cheia para ele poder nadar correndo pela região toda
    private static void keepFed(ServerPlayer player) {
        FoodData food = player.getFoodData();
        food.setFoodLevel(MAX_FOOD);
        food.setSaturation(MAX_FOOD);
    }

    // Quem cai no vazio da praia volta para a chegada dela (HIGHEST: antes da regra dos backrooms, que mandaria para a
    // chegada deles)
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && TRIPS.containsKey(player.getUUID())
                && player.getY() < player.level().getMinBuildHeight() - VOID_MARGIN) {
            ServerLevel level = player.serverLevel();
            teleport(player, level, Psychosis.findArrival(level, TheSeam.ARRIVAL_X, TheSeam.ARRIVAL_Z),
                    player.getYRot(), player.getXRot());
        }
    }

    // ===== Achar o corpo =====

    // HIGHEST: na praia valem as regras dos backrooms, que cancelam qualquer clique em entidades
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        clicked(event, event.getTarget());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        clicked(event, event.getTarget());
    }

    private static void clicked(PlayerInteractEvent event, Entity target) {
        if (!(target instanceof RepatriationBodyEntity body) || !body.isReplica()
                || !(event.getEntity() instanceof ServerPlayer player) || !player.getUUID().equals(body.getOwnerUUID())) {
            return;
        }
        if (event instanceof PlayerInteractEvent.EntityInteract interact) {
            interact.setCanceled(true);
            interact.setCancellationResult(InteractionResult.SUCCESS);
        } else if (event instanceof PlayerInteractEvent.EntityInteractSpecific specific) {
            specific.setCanceled(true);
            specific.setCancellationResult(InteractionResult.SUCCESS);
        }
        Trip trip = TRIPS.get(player.getUUID());
        if (trip != null && trip.replica().equals(body.getUUID())) {
            succeed(player);
        }
    }

    // ===== A volta =====

    private static void succeed(ServerPlayer player) {
        Trip trip = TRIPS.remove(player.getUUID());
        returnToBody(player, trip);
        player.setHealth(1.0f);
        player.removeAllEffects();
        player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, TOTEM_REGENERATION_TICKS, 1));
        player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, TOTEM_ABSORPTION_TICKS, 1));
        player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, TOTEM_FIRE_RESISTANCE_TICKS, 0));
        totemBurst(player);
        player.setData(ParticulaRegistry.REPATRIATION_COOLDOWN_END, player.level().getGameTime() + COOLDOWN_TICKS);
        player.displayClientMessage(Component.literal("Você se repatriou").withStyle(ChatFormatting.GRAY), true);
    }

    // O totem da imortalidade sem o totem girando na tela: no vanilla, as partículas, o som e a animação vêm juntos
    // num evento só (o 35), então aqui só as partículas e o som são mandados
    private static void totemBurst(ServerPlayer player) {
        ServerLevel level = (ServerLevel) player.level();
        level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, player.getX(), player.getY() + player.getBbHeight() / 2,
                player.getZ(), TOTEM_PARTICLES, player.getBbWidth() / 2, player.getBbHeight() / 4, player.getBbWidth() / 2, 0.5);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TOTEM_USE, player.getSoundSource(),
                1.0f, 1.0f);
    }

    // Morre de vez no lugar do corpo, sem cair pelo PlayerRevive, pelo golpe que o tinha matado
    private static void fail(ServerPlayer player) {
        Trip trip = TRIPS.remove(player.getUUID());
        PENDING.remove(player.getUUID());
        returnToBody(player, trip);
        DamageSource source = trip != null ? trip.source() : player.damageSources().generic();
        FAILING.add(player.getUUID());
        try {
            PlayerReviveCompat.killNow(player, source);
        } finally {
            FAILING.remove(player.getUUID());
        }
    }

    // De volta para onde o corpo ficou (ou, sem os dados, para o spawn do mundo); os dois corpos somem
    private static void returnToBody(ServerPlayer player, @Nullable Trip trip) {
        MinecraftServer server = player.server;
        CompoundTag persistent = player.getPersistentData();
        CompoundTag data = persistent.getCompound(DATA_TAG);
        persistent.remove(DATA_TAG);
        ServerLevel level = originLevel(server, data);
        Vec3 pos = new Vec3(data.getDouble("X"), data.getDouble("Y"), data.getDouble("Z"));
        if (level == null) {
            level = server.overworld();
            pos = Vec3.atBottomCenterOf(level.getSharedSpawnPos());
        }
        if (trip != null) {
            RepatriationBodyEntity body = body(server, player, trip);
            if (body != null) {
                pos = body.position();
                body.discard();
            }
            ServerLevel seam = server.getLevel(Psychosis.LEVEL);
            if (seam != null && seam.getEntity(trip.replica()) instanceof RepatriationBodyEntity replica) {
                replica.discard();
            }
        }
        player.closeContainer();
        teleport(player, level, pos, data.getFloat("YRot"), data.getFloat("XRot"));
        if (data.contains("Food")) {
            player.getFoodData().setFoodLevel(data.getInt("Food"));
            player.getFoodData().setSaturation(data.getFloat("Saturation"));
        }
    }

    @Nullable
    private static ServerLevel originLevel(MinecraftServer server, CompoundTag data) {
        ResourceLocation id = ResourceLocation.tryParse(data.getString("Dimension"));
        return id == null || data.isEmpty() ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    @Nullable
    private static RepatriationBodyEntity body(MinecraftServer server, ServerPlayer player, Trip trip) {
        ServerLevel level = originLevel(server, player.getPersistentData().getCompound(DATA_TAG));
        return level != null && level.getEntity(trip.body()) instanceof RepatriationBodyEntity body && body.isAlive() ? body : null;
    }

    // ===== Saída e desligamento =====

    // Sair do jogo no meio conta como não achar o corpo
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && isRepatriating(player)) {
            fail(player);
        }
    }

    // O servidor caiu (ou desligou) no meio: ao entrar de novo, ele falhou
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !isRepatriating(player)
                && player.getPersistentData().contains(DATA_TAG)) {
            fail(player);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        PENDING.clear();
        TRIPS.clear();
        FAILING.clear();
    }
}
