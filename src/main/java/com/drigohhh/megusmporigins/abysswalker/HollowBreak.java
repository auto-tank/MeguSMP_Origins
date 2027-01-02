package com.drigohhh.megusmporigins.abysswalker;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.combat.CombatLogRestore;
import com.drigohhh.megusmporigins.entity.DroppedItemEntity;
import com.drigohhh.megusmporigins.entity.pinoquio.DroppedHeartEntity;
import com.drigohhh.megusmporigins.entity.pinoquio.PinocchioStatueEntity;
import com.drigohhh.megusmporigins.inacabado.OutOfDraft;
import com.drigohhh.megusmporigins.monarca.Spectres;
import com.drigohhh.megusmporigins.network.RiftwalkHudPayload;
import com.drigohhh.megusmporigins.particula.Repatriation;
import com.drigohhh.megusmporigins.phantomfantasia.Psychosis;
import com.drigohhh.megusmporigins.pinoquio.ClockworkBody;
import com.drigohhh.megusmporigins.pinoquio.HeartRecords;
import com.drigohhh.megusmporigins.pinoquio.HeartTracker;
import com.drigohhh.megusmporigins.registry.abysswalker.AbysswalkerRegistry;
import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Hollow Break (a 5ª tecla, só no Evoluído; o poder do NeoOrigins só roda /megusmp_origins_hollow_break): o Abysswalker
// rompe o The Hollow e arrasta tudo em volta para uma arena só desta skill (HollowArena).
// - Canaliza por 5s com Lentidão III; qualquer dano interrompe, com 1 min de recarga. Não funciona de dentro do The
//   Hollow, dos backrooms, da psicose, da Repatriação ou do Abyss Veil.
// - No fim a ruptura se expande por 1s, até 40 blocos, levando cada ser vivo que ela alcança para a arena, na mesma
//   posição em volta do Abysswalker, encolhida para caber. Ficam de fora: chefes e mobs que não trocam de dimensão, os
//   animais aquáticos, os espectros do Monarca, quem está fora de alcance (o Abyss Veil, o Fora do Rascunho, a psicose, a
//   Repatriação, o Pinóquio petrificado) e quem está no criativo ou no espectador.
// - Todo jogador levado recebe o Ender Lock (EnderLock). O Abysswalker não: lá ele usa o Abyss Veil, pérolas e fruta do
//   coro, mas não o Riftwalk, o Rift Anchor nem o Abyssal Invitation, e ninguém de fora chega até ele. Enquanto estiver
//   lá, ele tem Força I e Resistência II.
// - Dura 5 min, ou até o Abysswalker usar a skill de novo, morrer ou sair do jogo. Aí cada um volta para onde estava (o
//   lugar de cada um fica salvo nele mesmo, no TAG), e o que caiu lá dentro (itens, corpos, flechas) vai para onde o dono
//   estava. Quem morre na arena renasce como sempre e não é trazido de volta.
// - Recarga: 15 min a partir do fim da arena.
// - Saindo do jogo no meio, quem foi levado continua preso; se ao voltar a arena já acabou, ele vai para casa. Se o
//   servidor cair com uma arena aberta, ela é esvaziada ao subir de novo (Openings guarda onde ela foi aberta).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class HollowBreak {
    public static final int CHANNEL_TICKS = 5 * 20;
    public static final double RADIUS = 40.0;
    public static final int ARENA_TICKS = 5 * 60 * 20;
    public static final int COOLDOWN_TICKS = 15 * 60 * 20;
    public static final int INTERRUPTED_COOLDOWN_TICKS = 60 * 20;
    private static final String NAME = "Hollow Break";

    // A ruptura alcança os 40 blocos em 1s
    private static final int RING_TICKS = 20;
    // Depois do fim a arena continua carregada mais um pouco: o que ainda aparecer nela (um corpo, um slime partido)
    // também volta
    private static final int CLOSING_TICKS = 3 * 20;
    private static final int SWEEP_INTERVAL = 20;
    // Uma arena de antes de o servidor cair espera as entidades dela carregarem por até 1 min
    private static final int MAX_LOADING_TICKS = 60 * 20;
    private static final int BUFF_TICKS = 15 * 20;
    private static final int STRENGTH_AMPLIFIER = 0;
    private static final int RESISTANCE_AMPLIFIER = 1;
    private static final int BUFF_REFRESH_TICKS = 11 * 20;
    private static final int BORDER_INTERVAL = 5 * 20;
    // Um corpo ou item a até isto de onde alguém morreu na arena é dele
    private static final double GRAVE_RADIUS = 10.0;
    // Devolvido no ar: Queda Lenta
    private static final double HIGH_FALL = 4.0;
    private static final int SOFT_LANDING_TICKS = 30 * 20;
    private static final String TAG = "megusmp_origins_hollow_break";
    private static final ParticleOptions RING_DUST = new DustParticleOptions(new Vector3f(0.55f, 0.2f, 0.95f), 2.5f);
    private static final ParticleOptions VOID_DUST = new DustParticleOptions(new Vector3f(0.06f, 0.0f, 0.12f), 3.0f);

    // Onde alguém estava antes de ser levado
    private record Home(ResourceKey<Level> dimension, Vec3 pos, float yRot, float xRot) {
        static Home of(Entity entity) {
            return new Home(entity.level().dimension(), entity.position(), entity.getYRot(), entity.getXRot());
        }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("dimension", this.dimension.location().toString());
            tag.putDouble("x", this.pos.x);
            tag.putDouble("y", this.pos.y);
            tag.putDouble("z", this.pos.z);
            tag.putFloat("y_rot", this.yRot);
            tag.putFloat("x_rot", this.xRot);
            return tag;
        }

        @Nullable
        static Home load(CompoundTag tag) {
            ResourceLocation dimension = ResourceLocation.tryParse(tag.getString("dimension"));
            return dimension == null || dimension.getPath().isEmpty() ? null
                    : new Home(ResourceKey.create(Registries.DIMENSION, dimension),
                    new Vec3(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z")),
                    tag.getFloat("y_rot"), tag.getFloat("x_rot"));
        }
    }

    // Alguém que foi levado morreu nesse ponto da arena
    private record Grave(Vec3 pos, Home home) {}

    private enum Phase { EXPANDING, OPEN, CLOSING }

    private static final class Arena {
        final UUID id = UUID.randomUUID();
        // null: uma arena de antes de o servidor cair, só para ser esvaziada
        @Nullable
        final UUID caster;
        final int slot;
        // Onde a ruptura foi aberta
        final Home center;
        // gameTime em que ela acaba
        final long endsAt;
        final Map<UUID, Home> homes = new HashMap<>();
        final List<Grave> graves = new ArrayList<>();
        Phase phase;
        int phaseTicks;
        int loadingTicks;

        Arena(@Nullable UUID caster, int slot, Home center, long endsAt, Phase phase) {
            this.caster = caster;
            this.slot = slot;
            this.center = center;
            this.endsAt = endsAt;
            this.phase = phase;
        }
    }

    // Só no servidor
    private static final Map<UUID, Integer> CHANNELING = new HashMap<>();
    private static final List<Arena> ARENAS = new ArrayList<>();
    // Para o relógio: a duração da última recarga (15 min, ou 1 min se foi interrompida)
    private static final Map<UUID, Integer> COOLDOWN_PHASE = new HashMap<>();
    // Devolvendo alguém agora: nem o Pinóquio petrificado fica para trás (ClockworkRules.onTravel)
    private static boolean returning;

    private HollowBreak() {}

    public static boolean isChanneling(Player player) {
        return CHANNELING.containsKey(player.getUUID());
    }

    public static boolean isReturning() {
        return returning;
    }

    @Nullable
    private static Arena arenaOf(ServerPlayer caster) {
        for (Arena arena : ARENAS) {
            if (arena.phase != Phase.CLOSING && caster.getUUID().equals(arena.caster)) {
                return arena;
            }
        }
        return null;
    }

    // A arena aberta para onde ele foi levado (a do TAG dele), ou null
    @Nullable
    private static Arena arenaHolding(Entity entity) {
        CompoundTag data = entity.getPersistentData();
        if (ARENAS.isEmpty() || !data.contains(TAG)) {
            return null;
        }
        UUID id = data.getCompound(TAG).getUUID("arena");
        for (Arena arena : ARENAS) {
            if (arena.phase != Phase.CLOSING && arena.id.equals(id)) {
                return arena;
            }
        }
        return null;
    }

    // ===== Usar =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_hollow_break")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    press(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void press(ServerPlayer player) {
        if (!VoidKeyCrafting.isEvolved(player) || !SkillClocks.freshPress(player, SkillClock.HOLLOW_BREAK)
                || !player.isAlive() || player.isSpectator() || isChanneling(player) || Riftwalk.isChanneling(player)) {
            return;
        }
        Arena arena = arenaOf(player);
        if (arena != null) {
            // De novo: todo mundo volta antes da hora
            if (arena.phase == Phase.OPEN) {
                finish(player.server, arena);
            }
            return;
        }
        if (SkillClocks.refuseIfCooling(player, player.getData(AbysswalkerRegistry.HOLLOW_BREAK_COOLDOWN_END) - COOLDOWN_TICKS,
                COOLDOWN_TICKS, NAME) || EnderLock.refuse(player)) {
            return;
        }
        if (TheHollow.isHollow(player.level()) || onForcedTrip(player) || AbyssVeil.isActive(player)
                || player.server.getLevel(TheHollow.LEVEL) == null) {
            message(player, "cannot", ChatFormatting.GRAY);
            return;
        }
        CHANNELING.put(player.getUUID(), 0);
        // A mesma barra embaixo da mira do Riftwalk: também enche em 5s
        RiftwalkHudPayload.send(player, true);
        sound(player.serverLevel(), player.position(), SoundEvents.PORTAL_TRIGGER, 0.8f, 0.5f);
    }

    // Numa viagem de outra mecânica do mod, que tem a volta dela (ou nos backrooms, onde ela acontece)
    private static boolean onForcedTrip(ServerPlayer player) {
        return Psychosis.isInPsychosis(player) || Repatriation.isRepatriating(player);
    }

    private static void message(ServerPlayer player, String key, ChatFormatting color) {
        player.displayClientMessage(Component.translatable("message.megusmp_origins.hollow_break." + key).withStyle(color), true);
    }

    private static void sound(ServerLevel level, Vec3 pos, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, pos.x, pos.y, pos.z, sound, SoundSource.PLAYERS, volume, pitch);
    }

    private static void startCooldown(ServerPlayer player, int ticks) {
        player.setData(AbysswalkerRegistry.HOLLOW_BREAK_COOLDOWN_END, player.level().getGameTime() + ticks);
        COOLDOWN_PHASE.put(player.getUUID(), ticks);
    }

    // ===== A canalização =====

    private static void tickChannels(MinecraftServer server) {
        for (UUID id : List.copyOf(CHANNELING.keySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null || !player.isAlive() || player.isSpectator() || !VoidKeyCrafting.isEvolved(player)) {
                CHANNELING.remove(id);
                if (player != null) {
                    RiftwalkHudPayload.send(player, false);
                }
                continue;
            }
            // No véu nada o atingiria: seria uma canalização impossível de interromper
            if (AbyssVeil.isActive(player)) {
                interrupt(player);
                continue;
            }
            int ticks = CHANNELING.merge(id, 1, Integer::sum);
            if (ticks >= CHANNEL_TICKS) {
                CHANNELING.remove(id);
                RiftwalkHudPayload.send(player, false);
                open(player);
                continue;
            }
            channel(player, ticks);
        }
    }

    private static void channel(ServerPlayer player, int ticks) {
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 5, 2, false, false, true));
        Riftwalk.spawnChannelParticles(player, ticks);
        ServerLevel level = player.serverLevel();
        // Um segundo anel, que se abre em volta dele conforme o Hollow cede
        double progress = ticks / (double) CHANNEL_TICKS;
        double radius = 1.5 + 5.0 * progress;
        ParticleBatch batch = new ParticleBatch(level);
        for (int i = 0; i < 10; i++) {
            double angle = -ticks * 0.08 + 2 * Math.PI * i / 10;
            batch.add(ParticleTypes.REVERSE_PORTAL, player.getX() + radius * Math.cos(angle), player.getY() + 0.2,
                    player.getZ() + radius * Math.sin(angle), 1, 0.0, 0.1, 0.0, 0.02);
        }
        batch.send();
        if (ticks % 20 == 0) {
            int seconds = ticks / 20;
            player.displayClientMessage(Component.translatable("message.megusmp_origins.hollow_break.channeling",
                    CHANNEL_TICKS / 20 - seconds).withStyle(ChatFormatting.LIGHT_PURPLE), true);
            sound(level, player.position(), SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.0f, 0.4f + seconds * 0.1f);
        }
        if (ticks == CHANNEL_TICKS - 30) {
            sound(level, player.position(), SoundEvents.WARDEN_SONIC_CHARGE, 2.0f, 0.6f);
        }
    }

    private static void interrupt(ServerPlayer player) {
        if (CHANNELING.remove(player.getUUID()) == null) {
            return;
        }
        RiftwalkHudPayload.send(player, false);
        startCooldown(player, INTERRUPTED_COOLDOWN_TICKS);
        message(player, "interrupted", ChatFormatting.GRAY);
        ServerLevel level = player.serverLevel();
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX(), player.getY() + 1.0, player.getZ(),
                40, 0.4, 0.6, 0.4, 0.1);
        sound(level, player.position(), SoundEvents.BEACON_DEACTIVATE, 1.0f, 0.5f);
    }

    // Qualquer dano interrompe, também o que só tirou corações de absorção (como no Riftwalk)
    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && isChanneling(player)
                && (event.getNewDamage() > 0 || event.getReduction(DamageContainer.Reduction.ABSORPTION) > 0)) {
            interrupt(player);
        }
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            interrupt(player);
        }
    }

    // ===== A ruptura =====

    private static void open(ServerPlayer caster) {
        MinecraftServer server = caster.server;
        ServerLevel hollow = server.getLevel(TheHollow.LEVEL);
        if (hollow == null) {
            return;
        }
        int slot = 0;
        while (isTaken(slot)) {
            slot++;
        }
        HollowArena.load(hollow, slot);
        HollowArena.build(hollow, slot);
        long now = caster.level().getGameTime();
        Arena arena = new Arena(caster.getUUID(), slot, Home.of(caster), now + RING_TICKS + ARENA_TICKS, Phase.EXPANDING);
        ARENAS.add(arena);
        openings(server).put(slot, arena.center);
        // Desde já, caso o servidor caia com a arena aberta: o fim dela reinicia a contagem
        startCooldown(caster, RING_TICKS + ARENA_TICKS + COOLDOWN_TICKS);

        ServerLevel level = caster.serverLevel();
        Vec3 pos = caster.position();
        level.sendParticles(ParticleTypes.SONIC_BOOM, pos.x, pos.y + 1.0, pos.z, 1, 0.0, 0.0, 0.0, 0.0);
        level.sendParticles(ParticleTypes.FLASH, pos.x, pos.y + 1.0, pos.z, 1, 0.0, 0.0, 0.0, 0.0);
        sound(level, pos, SoundEvents.WARDEN_SONIC_BOOM, 3.0f, 0.6f);
        sound(level, pos, SoundEvents.END_PORTAL_SPAWN, 2.0f, 0.7f);
    }

    private static boolean isTaken(int slot) {
        for (Arena arena : ARENAS) {
            if (arena.slot == slot) {
                return true;
            }
        }
        return false;
    }

    // Um tick da ruptura: o anel cresce e leva quem ele alcançou; no último, o próprio Abysswalker
    private static void expand(MinecraftServer server, Arena arena) {
        ServerLevel from = server.getLevel(arena.center.dimension());
        ServerLevel hollow = server.getLevel(TheHollow.LEVEL);
        ServerPlayer caster = server.getPlayerList().getPlayer(arena.caster);
        if (from == null || hollow == null || caster == null || !caster.isAlive() || caster.level() != from) {
            finish(server, arena);
            return;
        }
        Vec3 center = arena.center.pos();
        double radius = RADIUS * ++arena.phaseTicks / RING_TICKS;
        drawRing(from, center, radius);
        AABB area = new AABB(center, center).inflate(radius);
        for (LivingEntity being : from.getEntitiesOfClass(LivingEntity.class, area,
                being -> being != caster && being.distanceToSqr(center) <= radius * radius && canCarry(being))) {
            carry(hollow, arena, being);
        }
        if (arena.phaseTicks < RING_TICKS) {
            return;
        }
        carry(hollow, arena, caster);
        if (arenaHolding(caster) != arena) {
            // Alguma coisa não o deixou ir: sem ele, ninguém fica
            finish(server, arena);
            return;
        }
        arena.phase = Phase.OPEN;
        arena.phaseTicks = 0;
        Vec3 middle = HollowArena.center(arena.slot);
        hollow.sendParticles(ParticleTypes.FLASH, middle.x, middle.y + 1.0, middle.z, 1, 0.0, 0.0, 0.0, 0.0);
        hollow.sendParticles(ParticleTypes.REVERSE_PORTAL, middle.x, middle.y + 1.0, middle.z, 120, 4.0, 1.0, 4.0, 0.2);
        sound(hollow, middle, SoundEvents.END_PORTAL_SPAWN, 2.0f, 0.5f);
        sound(hollow, middle, SoundEvents.WARDEN_ROAR, 2.0f, 0.5f);
    }

    // Uma onda de partículas no raio, vista de longe (o normal do vanilla é só até 32 blocos)
    private static void drawRing(ServerLevel level, Vec3 center, double radius) {
        int points = 24 + (int) (radius * 2.0);
        ParticleBatch batch = ParticleBatch.far(level, 96.0);
        for (int i = 0; i < points; i++) {
            double angle = 2 * Math.PI * i / points;
            double x = center.x + radius * Math.cos(angle);
            double z = center.z + radius * Math.sin(angle);
            batch.add(i % 2 == 0 ? RING_DUST : VOID_DUST, x, center.y + 0.6, z, 2, 0.1, 0.6, 0.1, 0.0);
        }
        batch.send();
    }

    private static boolean canCarry(LivingEntity being) {
        if (!being.isAlive() || being.isSpectator()) {
            return false;
        }
        if (being instanceof ServerPlayer player) {
            return !player.isCreative() && !AbyssVeil.isActive(player) && !OutOfDraft.isActive(player)
                    && !onForcedTrip(player) && !ClockworkBody.isPetrified(player) && !EnderLock.isLocked(player);
        }
        return being instanceof Mob mob && !mob.isNoAi() && mob.canUsePortal(true) && !(mob instanceof WaterAnimal)
                && !mob.getType().is(MonarcaRegistry.UNCAPTURABLE) && !mob.getType().is(Tags.EntityTypes.TELEPORTING_NOT_SUPPORTED)
                && !Spectres.isSpectre(mob) && !isOwn(mob);
    }

    // Um mob ou entidade do próprio mod (duplicatas, corpos da psicose, correntes...): tem as próprias regras
    private static boolean isOwn(Entity entity) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getNamespace().equals(MeguSMPOrigins.MODID);
    }

    private static void carry(ServerLevel hollow, Arena arena, LivingEntity being) {
        Home home = Home.of(being);
        Vec3 arrival = HollowArena.arrival(arena.slot, being.position().subtract(arena.center.pos()), RADIUS);
        CompoundTag tag = home.save();
        tag.putUUID("arena", arena.id);
        // Montarias, barcos e carrinhos: cada um vai (ou fica) por si
        being.unRide();
        if (being instanceof ServerPlayer player) {
            TheHollow.travel(player, hollow, arrival, player.getYRot(), player.getXRot());
            if (player.level() != hollow) {
                return;
            }
            player.getPersistentData().put(TAG, tag);
            arena.homes.put(player.getUUID(), home);
            lock(player, arena);
            TheHollow.sendBorder(player);
            message(player, "dragged", ChatFormatting.LIGHT_PURPLE);
            return;
        }
        if (being instanceof Mob mob && mob.isLeashed()) {
            // A guia cai onde ele estava
            mob.dropLeash(true, true);
        }
        ServerLevel from = (ServerLevel) being.level();
        being.getPersistentData().put(TAG, tag);
        Entity moved = being.changeDimension(new DimensionTransition(hollow, arrival, Vec3.ZERO,
                being.getYRot(), being.getXRot(), DimensionTransition.DO_NOTHING));
        if (moved == null) {
            being.getPersistentData().remove(TAG);
            return;
        }
        arena.homes.put(moved.getUUID(), home);
        from.sendParticles(ParticleTypes.REVERSE_PORTAL, home.pos().x, home.pos().y + moved.getBbHeight() / 2, home.pos().z,
                16, 0.3, 0.4, 0.3, 0.1);
    }

    // ===== Na arena =====

    // O Abysswalker, dono da arena, fica sem o Ender Lock
    private static void lock(ServerPlayer player, Arena arena) {
        if (player.getUUID().equals(arena.caster)) {
            return;
        }
        int left = (int) Math.max(1, arena.endsAt - player.level().getGameTime());
        MobEffectInstance current = player.getEffect(AbysswalkerRegistry.ENDER_LOCK);
        if (current == null || Math.abs(current.getDuration() - left) > 2 * 20) {
            player.removeEffect(AbysswalkerRegistry.ENDER_LOCK);
            player.addEffect(new MobEffectInstance(AbysswalkerRegistry.ENDER_LOCK, left, 0, false, false, true));
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        syncClock(player);
        boolean taken = player.getPersistentData().contains(TAG);
        boolean inArena = HollowArena.isIn(player);
        if (!taken && !inArena || !player.isAlive()) {
            return;
        }
        if (!inArena) {
            // Um comando de OP o tirou de lá: está livre. Numa psicose ou na Repatriação, ele ainda volta
            if (!onForcedTrip(player)) {
                release(player);
            }
            return;
        }
        Arena arena = arenaHolding(player);
        if (arena == null) {
            // A arena dele acabou enquanto ele estava fora (ou ele nunca foi levado para lá): para casa
            if ((taken || !player.isCreative() && !player.isSpectator()) && player.tickCount % 20 == 0) {
                sendHome(player);
            }
            return;
        }
        if (player.tickCount % BORDER_INTERVAL == 0) {
            TheHollow.sendBorder(player);
        }
        if (player.isSpectator()) {
            return;
        }
        lock(player, arena);
        Vec3 inside = HollowArena.clamp(arena.slot, player);
        if (inside != player.position()) {
            player.teleportTo(player.serverLevel(), inside.x, inside.y, inside.z, player.getYRot(), player.getXRot());
            player.setDeltaMovement(Vec3.ZERO);
            player.resetFallDistance();
        }
        if (player.getUUID().equals(arena.caster)) {
            buff(player, MobEffects.DAMAGE_BOOST, STRENGTH_AMPLIFIER);
            buff(player, MobEffects.DAMAGE_RESISTANCE, RESISTANCE_AMPLIFIER);
        }
    }

    // Força I e Resistência II, renovadas antes de o ícone começar a piscar (um efeito mais forte dele fica como está)
    private static void buff(ServerPlayer player, Holder<MobEffect> effect, int amplifier) {
        MobEffectInstance current = player.getEffect(effect);
        if (current == null || current.getAmplifier() < amplifier || current.getAmplifier() == amplifier
                && !current.isInfiniteDuration() && current.getDuration() < BUFF_REFRESH_TICKS) {
            player.addEffect(new MobEffectInstance(effect, BUFF_TICKS, amplifier, false, false, true));
        }
    }

    // Tira o que sobrou do efeito da arena (uma poção dele, mais longa ou mais forte, fica)
    private static void removeBuff(ServerPlayer player, Holder<MobEffect> effect, int amplifier) {
        MobEffectInstance current = player.getEffect(effect);
        if (current != null && current.getAmplifier() == amplifier && !current.isInfiniteDuration()
                && current.getDuration() <= BUFF_TICKS && !current.isVisible()) {
            player.removeEffect(effect);
        }
    }

    // LOWEST: só a morte de verdade. Guarda de quem é o que cair ali
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead.level().isClientSide || ARENAS.isEmpty()) {
            return;
        }
        Arena arena = arenaHolding(dead);
        Home home = arena == null ? null : arena.homes.get(dead.getUUID());
        if (home != null && HollowArena.isIn(dead)) {
            arena.graves.add(new Grave(dead.position(), home));
        }
    }

    // ===== O fim =====

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        tickChannels(server);
        for (Arena arena : List.copyOf(ARENAS)) {
            switch (arena.phase) {
                case EXPANDING -> expand(server, arena);
                case OPEN -> {
                    ServerPlayer caster = server.getPlayerList().getPlayer(arena.caster);
                    // Renascido, ele já não tem o TAG: a morte dele também encerra a arena
                    if (caster == null || !caster.isAlive() || arenaHolding(caster) != arena
                            || server.overworld().getGameTime() >= arena.endsAt) {
                        finish(server, arena);
                    }
                }
                case CLOSING -> close(server, arena);
            }
        }
    }

    // Todo mundo volta para onde estava
    private static void finish(MinecraftServer server, Arena arena) {
        List<ServerPlayer> held = new ArrayList<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.isAlive() && HollowArena.isIn(player) && arenaHolding(player) == arena) {
                held.add(player);
            }
        }
        arena.phase = Phase.CLOSING;
        arena.phaseTicks = 0;
        ServerPlayer caster = arena.caster == null ? null : server.getPlayerList().getPlayer(arena.caster);
        if (caster != null) {
            startCooldown(caster, COOLDOWN_TICKS);
        }
        for (ServerPlayer player : held) {
            sendHome(player);
            message(player, "returned", ChatFormatting.LIGHT_PURPLE);
        }
        sweep(server, arena);
    }

    // A arena vazia ainda é conferida por uns segundos antes de ser descarregada
    private static void close(MinecraftServer server, Arena arena) {
        ServerLevel hollow = server.getLevel(TheHollow.LEVEL);
        if (hollow != null && !HollowArena.entitiesLoaded(hollow, arena.slot) && ++arena.loadingTicks < MAX_LOADING_TICKS) {
            return;
        }
        if (++arena.phaseTicks % SWEEP_INTERVAL == 0) {
            sweep(server, arena);
        }
        if (arena.phaseTicks >= CLOSING_TICKS) {
            ARENAS.remove(arena);
            openings(server).remove(arena.slot);
            if (hollow != null) {
                HollowArena.unload(hollow, arena.slot);
            }
        }
    }

    // Devolve um jogador. Se algo impedir, ele continua com o TAG e onPlayerTick tenta de novo
    private static void sendHome(ServerPlayer player) {
        Home home = Home.load(player.getPersistentData().getCompound(TAG));
        ServerLevel level = home == null ? null : player.server.getLevel(home.dimension());
        returning = true;
        try {
            player.unRide();
            if (level == null || !TheHollow.hasGroundBelow(level, home.pos())) {
                // Sem volta (a dimensão sumiu, ou ele caía no void): a última posição boa dele, ou o spawn
                TheHollow.sendBack(player);
            } else {
                TheHollow.travel(player, level, TheHollow.findSafeSpot(level, player, home.pos()), home.yRot(), home.xRot());
            }
        } finally {
            returning = false;
        }
        if (HollowArena.isIn(player)) {
            return;
        }
        release(player);
        if (!player.isInWater() && !player.getAbilities().flying
                && player.level().noBlockCollision(player, player.getBoundingBox().expandTowards(0.0, -HIGH_FALL, 0.0))) {
            player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, SOFT_LANDING_TICKS, 0, false, false, true));
        }
    }

    private static void release(ServerPlayer player) {
        player.getPersistentData().remove(TAG);
        player.removeEffect(AbysswalkerRegistry.ENDER_LOCK);
        removeBuff(player, MobEffects.DAMAGE_BOOST, STRENGTH_AMPLIFIER);
        removeBuff(player, MobEffects.DAMAGE_RESISTANCE, RESISTANCE_AMPLIFIER);
    }

    // Tudo que não é jogador e ainda está na arena: os mobs voltam para onde estavam; itens, corpos, experiência, flechas
    // e o resto vão para onde o dono estava (ver homeOf)
    private static void sweep(MinecraftServer server, Arena arena) {
        ServerLevel hollow = server.getLevel(TheHollow.LEVEL);
        if (hollow == null) {
            return;
        }
        for (Entity entity : hollow.getEntities((Entity) null, HollowArena.box(arena.slot), entity -> !(entity instanceof Player))) {
            if (entity.isRemoved() || Spectres.isSpectre(entity)
                    || isOwn(entity) && !(entity instanceof DroppedItemEntity || entity instanceof PinocchioStatueEntity)) {
                continue;
            }
            if (entity instanceof Projectile && !(entity instanceof AbstractArrow) || entity instanceof AreaEffectCloud
                    || entity instanceof PrimedTnt || entity instanceof EvokerFangs || entity instanceof LightningBolt) {
                // O que só existia para a luta acaba com ela
                entity.discard();
                continue;
            }
            returnEntity(server, arena, entity);
        }
    }

    private static void returnEntity(MinecraftServer server, Arena arena, Entity entity) {
        Home home = homeOf(server, arena, entity);
        ServerLevel level = server.getLevel(home.dimension());
        if (level == null || !TheHollow.hasGroundBelow(level, home.pos())) {
            home = arena.center;
            level = server.getLevel(home.dimension());
        }
        if (level == null) {
            level = server.overworld();
            home = new Home(Level.OVERWORLD, Vec3.atBottomCenterOf(level.getSharedSpawnPos()), 0.0f, 0.0f);
        }
        Vec3 spot = TheHollow.findSafeSpot(level, entity, home.pos());
        entity.unRide();
        entity.resetFallDistance();
        Entity moved = entity.changeDimension(new DimensionTransition(level, spot, Vec3.ZERO, home.yRot(), home.xRot(),
                DimensionTransition.PLACE_PORTAL_TICKET));
        if (moved == null) {
            return;
        }
        moved.getPersistentData().remove(TAG);
        // Quem guarda onde estas coisas estão precisa saber do lugar novo
        if (moved instanceof PinocchioStatueEntity statue) {
            ClockworkBody.onStatueMoved(statue);
        } else if (moved instanceof DroppedHeartEntity heart) {
            HeartTracker.onGround(heart);
        } else if (BuiltInRegistries.ENTITY_TYPE.getKey(moved.getType()).equals(CombatLogRestore.CORPSE)) {
            CombatLogRestore.onCorpseMoved(server, moved);
        }
    }

    // De onde veio: o que está salvo nele (os mobs); o lugar do dono (a estátua e o Órgão P do Pinóquio); o de quem morreu
    // por perto; ou, sem nada disso, onde a ruptura foi aberta
    private static Home homeOf(MinecraftServer server, Arena arena, Entity entity) {
        Home saved = entity.getPersistentData().contains(TAG) ? Home.load(entity.getPersistentData().getCompound(TAG)) : null;
        if (saved != null) {
            return saved;
        }
        UUID owner = null;
        if (entity instanceof PinocchioStatueEntity statue) {
            owner = statue.getOwnerUUID();
        } else if (entity instanceof DroppedHeartEntity heart) {
            HeartRecords.Record record = HeartTracker.recordOf(server, heart.getItem());
            owner = record == null ? null : record.owner;
        }
        Home ownerHome = owner == null ? null : arena.homes.get(owner);
        if (ownerHome != null) {
            return ownerHome;
        }
        Home nearest = arena.center;
        double best = GRAVE_RADIUS * GRAVE_RADIUS;
        for (Grave grave : arena.graves) {
            double distance = grave.pos().distanceToSqr(entity.position());
            if (distance < best) {
                best = distance;
                nearest = grave.home();
            }
        }
        return nearest;
    }

    // ===== Sair do jogo e desligar =====

    // O Abysswalker saiu: a arena acaba no próximo tick (depois de um eventual corpo de combat log cair nela), mas a
    // recarga precisa ser gravada agora, antes de o jogador ser salvo
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        CHANNELING.remove(player.getUUID());
        if (arenaOf(player) != null) {
            startCooldown(player, COOLDOWN_TICKS);
        }
        COOLDOWN_PHASE.remove(player.getUUID());
    }

    // Com os jogadores ainda conectados e antes de o mundo ser salvo: todos voltam para casa
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        MinecraftServer server = event.getServer();
        ServerLevel hollow = server.getLevel(TheHollow.LEVEL);
        for (Arena arena : List.copyOf(ARENAS)) {
            if (arena.phase != Phase.CLOSING) {
                finish(server, arena);
            }
            // Uma arena que ainda nem tinha carregado as entidades fica anotada para a próxima vez
            if (hollow != null && HollowArena.entitiesLoaded(hollow, arena.slot)) {
                openings(server).remove(arena.slot);
            }
        }
        ARENAS.clear();
        CHANNELING.clear();
        COOLDOWN_PHASE.clear();
    }

    // O servidor caiu com alguma arena aberta: o que ficou nela volta assim que ela carregar (os jogadores voltam ao
    // entrar, em onPlayerTick)
    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        ServerLevel hollow = server.getLevel(TheHollow.LEVEL);
        if (hollow == null) {
            return;
        }
        openings(server).slots.forEach((slot, center) -> {
            HollowArena.load(hollow, slot);
            ARENAS.add(new Arena(null, slot, center, 0L, Phase.CLOSING));
        });
    }

    // O relógio acima da fome: os 5 min da arena e depois a recarga
    private static void syncClock(ServerPlayer player) {
        boolean evolved = VoidKeyCrafting.isEvolved(player);
        Arena arena = evolved ? arenaOf(player) : null;
        SkillClocks.sync(player, SkillClock.HOLLOW_BREAK, evolved, arena == null ? 0L : arena.endsAt, ARENA_TICKS, 0L, 0,
                player.getData(AbysswalkerRegistry.HOLLOW_BREAK_COOLDOWN_END),
                COOLDOWN_PHASE.getOrDefault(player.getUUID(), COOLDOWN_TICKS));
    }

    // ===== As arenas abertas (salvas com o mundo, para o caso de o servidor cair) =====

    private static Openings openings(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(Openings.FACTORY, Openings.NAME);
    }

    private static final class Openings extends SavedData {
        static final String NAME = MeguSMPOrigins.MODID + "_hollow_break";
        static final SavedData.Factory<Openings> FACTORY = new SavedData.Factory<>(Openings::new, Openings::load, null);

        final Map<Integer, Home> slots = new HashMap<>();

        void put(int slot, Home center) {
            this.slots.put(slot, center);
            setDirty();
        }

        void remove(int slot) {
            if (this.slots.remove(slot) != null) {
                setDirty();
            }
        }

        static Openings load(CompoundTag tag, HolderLookup.Provider registries) {
            Openings openings = new Openings();
            for (Tag entry : tag.getList("open", Tag.TAG_COMPOUND)) {
                Home center = Home.load((CompoundTag) entry);
                if (center != null) {
                    openings.slots.put(((CompoundTag) entry).getInt("slot"), center);
                }
            }
            return openings;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag open = new ListTag();
            this.slots.forEach((slot, center) -> {
                CompoundTag entry = center.save();
                entry.putInt("slot", slot);
                open.add(entry);
            });
            tag.put("open", open);
            return tag;
        }
    }
}
