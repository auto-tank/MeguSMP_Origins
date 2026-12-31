package com.drigohhh.megusmporigins.abysswalker;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.util.KillCreditMemory;
import com.drigohhh.megusmporigins.inacabado.OutOfDraft;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.registry.abysswalker.AbysswalkerRegistry;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Abyss Veil: o poder do NeoOrigins só roda /megusmp_origins_abyss_veil, que alterna entre entrar e sair.
// No véu o Abysswalker fica num estado entre o mundo e o The Hollow, como o Fora do Rascunho do Inacabado: ninguém o
// vê (só as partículas que ele vai deixando), nada o atinge e ele não afeta nada (sem dano, sem quebrar ou colocar
// blocos, sem pegar itens). Ele continua vendo todos os mobs e jogadores, num mundo pintado de roxo (AbyssVeilView).
// - Combustível: a barra acima da fome (VeilFuelHud), até 30s, guardada no atributo megusmp_origins:veil_fuel. Enche matando:
//   1s por mob passivo, 2s por mob hostil e 8s por jogador, e fora do véu recarrega sozinha devagar (vazia enche em
//   15 minutos). No véu gasta 1s por segundo, menos dentro do The Hollow,
//   onde é infinito. Sem combustível não dá para entrar (no The Hollow dá). Ao morrer a reserva se perde.
// - Com a barra vazia ele ainda pode ficar, mas toma 10 de dano direto na vida a cada segundo a mais.
// - Velocidade I aos 10s no véu, II aos 20s e III aos 25s; ao sair perde tudo.
// - Só dá para sair depois de 1s; a recarga de 3s começa ao sair.
// Quem não o vê é decidido pelos mesmos powers de visão do Fora do Rascunho (ver OutOfDraft.refreshVision).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class AbyssVeil {
    public static final ResourceKey<DamageType> VOID_STRAIN =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "abyss_veil"));

    public static final int MAX_FUEL_TICKS = 30 * 20;
    public static final int MIN_STAY_TICKS = 20;
    public static final int COOLDOWN_TICKS = 3 * 20;
    public static final int OVERTIME_INTERVAL_TICKS = 20;
    public static final float OVERTIME_DAMAGE = 10.0f;
    private static final int SPEED_I_TICKS = 10 * 20;
    private static final int SPEED_II_TICKS = 20 * 20;
    private static final int SPEED_III_TICKS = 25 * 20;
    // Um pouco mais que um tick: some logo depois de sair do véu
    private static final int SPEED_EFFECT_TICKS = 10;
    private static final int FUEL_PER_PASSIVE = 1 * 20;
    private static final int FUEL_PER_HOSTILE = 2 * 20;
    private static final int FUEL_PER_PLAYER = 8 * 20;
    // Recarga lenta fora do véu: 1 tick de combustível a cada 1,5s, então a barra vazia (30s) enche em 15 minutos
    private static final int REGEN_INTERVAL_TICKS = 30;
    // De quanto em quanto tempo as partículas do End saem de onde ele está
    private static final int TRAIL_INTERVAL_TICKS = 4;
    // Mobs nesse raio que estavam mirando nele perdem o alvo ao entrar
    private static final double FORGET_RADIUS = 64;

    // Quem está no véu (só no servidor). "pressesAtStart": segurar a tecla gera repetições que o NeoOrigins também
    // entende como ativação, então só um aperto novo (SkillKeyPayload) tira do véu.
    private static final class State {
        final int pressesAtStart;
        int ticks;
        // Ticks no véu com a barra vazia (fora do The Hollow)
        int overtime;

        State(int pressesAtStart) {
            this.pressesAtStart = pressesAtStart;
        }
    }

    private static final Map<UUID, State> ACTIVE = new HashMap<>();
    // Quem ele estava enfrentando ao entrar no véu (ver KillCreditMemory)
    private static final KillCreditMemory FLED = new KillCreditMemory();

    private AbyssVeil() {}

    // Chamado pelo poder do Abyss Veil no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_abyss_veil")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    toggle(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void toggle(ServerPlayer player) {
        State state = ACTIVE.get(player.getUUID());
        if (state != null) {
            if (state.ticks >= MIN_STAY_TICKS && SkillKeyPayload.presses(player) > state.pressesAtStart) {
                stop(player, true);
            }
            return;
        }
        long remaining = remainingCooldown(player);
        if (remaining > 0) {
            player.displayClientMessage(Component.literal("Abyss Veil em recarga (" + (remaining + 19) / 20 + "s)"), true);
            return;
        }
        if (getFuel(player) <= 0 && !TheHollow.isHollow(player.level())) {
            player.displayClientMessage(Component.literal("Sem combustível para o Abyss Veil"), true);
            return;
        }
        start(player);
    }

    private static void start(ServerPlayer player) {
        ACTIVE.put(player.getUUID(), new State(SkillKeyPayload.presses(player)));
        // Quem ele estava enfrentando: se o vazio o levar, a morte é "fugindo de" quem era
        FLED.remember(player);
        addMarker(player);
        forgetTargets(player);
        veilEffects(player, 0.6f);
        OutOfDraft.refreshVision(player.server, null);
    }

    // Volta ao mundo normal. A recarga só não começa ao sair do servidor.
    private static void stop(ServerPlayer player, boolean cooldown) {
        if (ACTIVE.remove(player.getUUID()) == null) {
            return;
        }
        FLED.forget(player);
        player.removeEffect(AbysswalkerRegistry.ABYSS_VEIL);
        if (cooldown) {
            player.setData(AbysswalkerRegistry.ABYSS_VEIL_COOLDOWN_END, player.level().getGameTime() + COOLDOWN_TICKS);
        }
        veilEffects(player, 1.2f);
        OutOfDraft.refreshVision(player.server, null);
    }

    public static boolean isActive(Player player) {
        return ACTIVE.containsKey(player.getUUID());
    }

    public static boolean anyActive() {
        return !ACTIVE.isEmpty();
    }

    // Sem ícone nem partículas: quem ficou para trás não pode ver o redemoinho de poção de quem sumiu
    private static void addMarker(ServerPlayer player) {
        player.addEffect(new MobEffectInstance(AbysswalkerRegistry.ABYSS_VEIL, MobEffectInstance.INFINITE_DURATION,
                0, false, false, false));
    }

    // Nunca passa dos 3s, mesmo se o relógio do mundo voltar (como nas outras skills do Abysswalker)
    private static long remainingCooldown(ServerPlayer player) {
        if (!player.hasData(AbysswalkerRegistry.ABYSS_VEIL_COOLDOWN_END)) {
            return 0;
        }
        long remaining = player.getData(AbysswalkerRegistry.ABYSS_VEIL_COOLDOWN_END) - player.level().getGameTime();
        return Math.clamp(remaining, 0, COOLDOWN_TICKS);
    }

    // === Combustível ===

    public static int getFuel(Player player) {
        return (int) player.getAttributeBaseValue(AbysswalkerRegistry.VEIL_FUEL);
    }

    private static void setFuel(Player player, int ticks) {
        AttributeInstance instance = player.getAttribute(AbysswalkerRegistry.VEIL_FUEL);
        if (instance != null) {
            instance.setBaseValue(Mth.clamp(ticks, 0, MAX_FUEL_TICKS));
        }
    }

    // LOWEST: só conta a morte se nenhum outro mod (totem, revive) a cancelou antes
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onKill(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (!(event.getSource().getEntity() instanceof ServerPlayer killer) || victim == killer
                || victim instanceof ArmorStand || !VoidKeyCrafting.isAbysswalker(killer)) {
            return;
        }
        int gained = victim instanceof Player ? FUEL_PER_PLAYER : victim instanceof Enemy ? FUEL_PER_HOSTILE : FUEL_PER_PASSIVE;
        setFuel(killer, getFuel(killer) + gained);
    }

    // Ao morrer a reserva se perde
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (event.isWasDeath()) {
            setFuel(event.getEntity(), 0);
        }
    }

    // === No véu ===

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        // Cópia das chaves: o dano pode matar o jogador, e a morte o tira do mapa no meio do laço
        for (UUID uuid : List.copyOf(ACTIVE.keySet())) {
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(uuid);
            if (player == null) {
                ACTIVE.remove(uuid);
                OutOfDraft.refreshVision(event.getServer(), null);
                continue;
            }
            if (player.isDeadOrDying()) {
                stop(player, true);
                continue;
            }
            State state = ACTIVE.get(uuid);
            int ticks = ++state.ticks;

            // Se algo tirou o efeito (/effect clear, outro mod), ele volta: é o que o esconde dos outros
            if (!player.hasEffect(AbysswalkerRegistry.ABYSS_VEIL)) {
                addMarker(player);
            }
            if (ticks % TRAIL_INTERVAL_TICKS == 0) {
                player.serverLevel().sendParticles(ParticleTypes.PORTAL, player.getX(), player.getY() + 1.0,
                        player.getZ(), 6, 0.25, 0.5, 0.25, 0.3);
            }
            applySpeed(player, ticks);
            spendFuel(player, state);
        }
        if (event.getServer().getTickCount() % REGEN_INTERVAL_TICKS == 0) {
            regenFuel(event.getServer().getPlayerList().getPlayers());
        }
    }

    // Recarga lenta: quem não está no véu ganha 1 tick de combustível
    private static void regenFuel(List<ServerPlayer> players) {
        for (ServerPlayer player : players) {
            if (player.isAlive() && !ACTIVE.containsKey(player.getUUID()) && getFuel(player) < MAX_FUEL_TICKS
                    && VoidKeyCrafting.isAbysswalker(player)) {
                setFuel(player, getFuel(player) + 1);
            }
        }
    }

    private static void applySpeed(ServerPlayer player, int ticks) {
        int amplifier = ticks >= SPEED_III_TICKS ? 2 : ticks >= SPEED_II_TICKS ? 1 : ticks >= SPEED_I_TICKS ? 0 : -1;
        if (amplifier >= 0) {
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, SPEED_EFFECT_TICKS, amplifier,
                    false, false, true));
        }
    }

    // 1 tick de combustível por tick no véu; dentro do The Hollow não gasta. Com a barra vazia, 10 de dano por segundo.
    private static void spendFuel(ServerPlayer player, State state) {
        if (TheHollow.isHollow(player.level())) {
            return;
        }
        int fuel = getFuel(player);
        if (fuel > 0) {
            setFuel(player, fuel - 1);
            return;
        }
        if (++state.overtime % OVERTIME_INTERVAL_TICKS == 0) {
            FLED.restore(player);
            player.hurt(voidStrain(player), OVERTIME_DAMAGE);
        }
    }

    private static DamageSource voidStrain(ServerPlayer player) {
        return new DamageSource(player.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(VOID_STRAIN));
    }

    // Quem fica para trás vê o jogador se dissolver (ou voltar) no lugar
    private static void veilEffects(ServerPlayer player, float pitch) {
        ((ServerLevel) player.level()).sendParticles(ParticleTypes.REVERSE_PORTAL,
                player.getX(), player.getY() + 1.0, player.getZ(), 40, 0.3, 0.6, 0.3, 0.05);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, pitch);
    }

    private static void forgetTargets(ServerPlayer player) {
        for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(FORGET_RADIUS))) {
            if (mob.getTarget() == player) {
                mob.setTarget(null);
            }
            Brain<?> brain = mob.getBrain();
            if (brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
                    && brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == player) {
                brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
            }
        }
    }

    // === Regras do véu (as mesmas do Fora do Rascunho) ===

    // Nada causa dano nele (só o próprio véu com a barra vazia, o void e o /kill), e ele não causa dano em nada
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().is(VOID_STRAIN)) {
            // Direto na vida: os corações de absorção não seguram
            event.addReductionModifier(DamageContainer.Reduction.ABSORPTION, (container, reduction) -> 0);
            return;
        }
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        if (event.getEntity() instanceof Player player && isActive(player)) {
            event.setCanceled(true);
            return;
        }
        if (event.getSource().getEntity() instanceof Player player && isActive(player)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        if (isActive(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    // Mobs não conseguem mirar em quem não está mais ali
    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        if (event.getNewAboutToBeSetTarget() instanceof Player player && isActive(player)) {
            event.setCanceled(true);
        }
    }

    // Flechas e outros projéteis atravessam
    @SubscribeEvent
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        if (event.getRayTraceResult() instanceof EntityHitResult hit
                && hit.getEntity() instanceof Player player && isActive(player)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (isActive(event.getPlayer())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getEntity() instanceof Player player && isActive(player)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onItemPickup(ItemEntityPickupEvent.Pre event) {
        if (isActive(event.getPlayer())) {
            event.setCanPickup(TriState.FALSE);
        }
    }

    @SubscribeEvent
    public static void onXpPickup(PlayerXpEvent.PickupXp event) {
        if (isActive(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    // Morrer devolve ao mundo normal mesmo quando outro mod cancela a morte (como no Fora do Rascunho)
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            stop(player, true);
        }
    }

    // O efeito fica salvo no jogador: se ele saiu (ou o servidor caiu) no véu, some ao entrar.
    // Os powers de visão são limpos pelo OutOfDraft.onLoggedIn.
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        event.getEntity().removeEffect(AbysswalkerRegistry.ABYSS_VEIL);
    }

    // Sair do servidor no véu o devolve ao mundo (sem recarga)
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && ACTIVE.remove(player.getUUID()) != null) {
            FLED.forget(player);
            player.removeEffect(AbysswalkerRegistry.ABYSS_VEIL);
            OutOfDraft.refreshVision(player.server, player);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        ACTIVE.clear();
    }
}
