package com.drigohhh.megusmporigins.inacabado;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.util.KillCreditMemory;
import com.drigohhh.megusmporigins.abysswalker.AbyssVeil;
import com.drigohhh.megusmporigins.registry.inacabado.InacabadoRegistry;
import com.drigohhh.megusmporigins.skillclock.Cooldowns;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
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

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Fora do Rascunho: o poder do NeoOrigins só roda /megusmp_origins_out_of_draft, que alterna entre entrar e sair.
// Fora do rascunho o jogador vai para uma cópia sem cor do mundo, onde só ele existe: fica mais rápido (efeito
// megusmp_origins:out_of_draft), ninguém o vê, nada o atinge e ele não afeta nada (sem dano, sem quebrar ou colocar blocos, sem
// pegar itens). A partir de 5s ele começa a se desfazer: 2 de dano aos 5s, 4 aos 6s, 8 aos 7s... direto na vida.
// A recarga começa ao sair (por isso ela é controlada aqui e não pelo NeoOrigins, que bloquearia o aperto de saída).
//
// No Inacabado Evoluído ele ainda vê quem ficou no rascunho, e segurar a tecla lá fora marca até três criaturas, que
// ficam lentas quando ele volta (DraftMarks).
//
// Quem some de vista de quem é feito pelo power neoorigins:prevent_entity_render, concedido e revogado com
// /power grant|revoke (ver syncVision). O preto e branco e o silêncio ficam no cliente (OutOfDraftView).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class OutOfDraft {
    // Quem ele estava enfrentando ao sair do rascunho (ver KillCreditMemory)
    private static final KillCreditMemory FLED = new KillCreditMemory();

    public static final ResourceKey<DamageType> UNRAVELING =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "unraveling"));

    public static final int SAFE_TICKS = 5 * 20;
    public static final int DAMAGE_INTERVAL_TICKS = 20;
    public static final float FIRST_DAMAGE = 2.0f;
    public static final int COOLDOWN_TICKS = 20 * 20;
    // Mobs nesse raio que estavam mirando nele perdem o alvo ao entrar
    public static final double FORGET_RADIUS = 64;
    // De quanto em quanto tempo os traços (as mesmas partículas dos engasgos do Traço de Retorno) se soltam dele
    public static final int TRACE_PARTICLE_INTERVAL_TICKS = 4;

    // O que cada jogador deixa de ver. O NeoOrigins guarda uma lista de entidades escondidas por jogador, então cada
    // um só pode ter UM desses powers por vez (dois ficariam sobrescrevendo a lista um do outro).
    private enum Vision {
        NORMAL(null),
        // Quem está fora não vê nenhum ser vivo (menos no Evoluído, que vê quem ficou: usa a LEFT_BEHIND)
        OUT("megusmp_origins:inacabado/fora_do_rascunho_visao"),
        // Quem ficou não vê quem está fora (quem tem o efeito megusmp_origins:out_of_draft) nem quem está no Abyss Veil do
        // Abysswalker (megusmp_origins:abyss_veil), que usa esta mesma visão
        LEFT_BEHIND("megusmp_origins:inacabado/fora_do_rascunho_ocultar");

        @Nullable final String power;

        Vision(@Nullable String power) {
            this.power = power;
        }
    }

    // Jogador fora do rascunho → há quantos ticks está lá (só no servidor)
    private static final Map<UUID, Integer> ACTIVE = new HashMap<>();
    // gameTime em que a recarga de cada jogador termina (só no servidor)
    private static final Cooldowns COOLDOWN = new Cooldowns();
    // Power de visão que cada jogador online recebeu (só no servidor; ausente = NORMAL)
    private static final Map<UUID, Vision> VISION = new HashMap<>();

    private OutOfDraft() {}

    // Chamado pelo poder do Fora do Rascunho no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_out_of_draft")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    toggle(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void toggle(ServerPlayer player) {
        // A repetição de quem segura a tecla não conta: entraria e sairia sem parar
        if (!SkillClocks.freshPress(player, SkillClock.OUT_OF_DRAFT)) {
            return;
        }
        if (isActive(player)) {
            if (!DraftMarks.press(player)) {
                stop(player);
            }
            return;
        }
        long remaining = COOLDOWN.remaining(player);
        if (remaining > 0) {
            player.displayClientMessage(Component.literal("Fora do Rascunho em recarga ("
                    + (remaining + 19) / 20 + "s)"), true);
            return;
        }
        start(player);
    }

    private static void start(ServerPlayer player) {
        ACTIVE.put(player.getUUID(), 0);
        DraftMarks.start(player);
        // Quem ele estava enfrentando: se ele se desfizer, a morte é "enquanto fugia de" quem era
        FLED.remember(player);
        addMarker(player);
        forgetTargets(player);
        fadeEffects(player, 0.6f);
        syncVision(player.server, null);
    }

    // Volta ao rascunho (também ao usar o Traço de Retorno) e começa a recarga
    public static void stop(ServerPlayer player) {
        end(player, true);
    }

    // returned = false: ele morreu lá fora
    private static void end(ServerPlayer player, boolean returned) {
        if (ACTIVE.remove(player.getUUID()) == null) {
            return;
        }
        DraftMarks.finish(player, returned);
        FLED.forget(player);
        player.removeEffect(InacabadoRegistry.OUT_OF_DRAFT);
        COOLDOWN.start(player, COOLDOWN_TICKS);
        fadeEffects(player, 1.2f);
        syncVision(player.server, null);
    }

    // Sem ícone nem partículas: quem ficou para trás não pode ver o redemoinho de poção de quem sumiu
    private static void addMarker(ServerPlayer player) {
        player.addEffect(new MobEffectInstance(InacabadoRegistry.OUT_OF_DRAFT, MobEffectInstance.INFINITE_DURATION,
                0, false, false, false));
    }

    // Dá a cada jogador online o power de visão que ele deve ter agora e tira o que não deve mais ter.
    // `leaving` é quem está saindo do servidor (ainda aparece na lista durante o evento de logout).
    private static void syncVision(MinecraftServer server, @Nullable ServerPlayer leaving) {
        boolean anyoneOut = !ACTIVE.isEmpty() || AbyssVeil.anyActive();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player == leaving) {
                continue;
            }
            Vision desired = ACTIVE.containsKey(player.getUUID()) && !DraftMarks.isWatching(player) ? Vision.OUT
                    : anyoneOut ? Vision.LEFT_BEHIND : Vision.NORMAL;
            setVision(player, desired);
        }
    }

    // Chamado pelo Abyss Veil (Abysswalker) ao entrar e sair: os dois estados dividem os mesmos powers de visão, porque
    // cada jogador só pode ter um prevent_entity_render por vez
    public static void refreshVision(MinecraftServer server, @Nullable ServerPlayer leaving) {
        syncVision(server, leaving);
    }

    private static void setVision(ServerPlayer player, Vision desired) {
        Vision current = VISION.getOrDefault(player.getUUID(), Vision.NORMAL);
        if (current == desired) {
            return;
        }
        // Revoga antes de conceder, para nunca ter dois prevent_entity_render ao mesmo tempo
        powerCommand(player, "revoke", current);
        powerCommand(player, "grant", desired);
        if (desired == Vision.NORMAL) {
            VISION.remove(player.getUUID());
        } else {
            VISION.put(player.getUUID(), desired);
        }
    }

    private static void powerCommand(ServerPlayer player, String action, Vision vision) {
        if (vision.power != null) {
            MinecraftServer server = player.server;
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                    "power " + action + " " + player.getStringUUID() + " " + vision.power);
        }
    }

    public static boolean isActive(Player player) {
        return ACTIVE.containsKey(player.getUUID());
    }

    // Quem fica para trás vê o jogador se desfazer (ou se refazer) no lugar
    private static void fadeEffects(ServerPlayer player, float pitch) {
        ((ServerLevel) player.level()).sendParticles(ParticleTypes.WHITE_ASH,
                player.getX(), player.getY() + 1.0, player.getZ(), 40, 0.3, 0.6, 0.3, 0.02);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1.0f, pitch);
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

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        // Cópia das chaves: o dano pode matar o jogador, e a morte o tira do mapa no meio do laço
        for (UUID uuid : List.copyOf(ACTIVE.keySet())) {
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(uuid);
            if (player == null) {
                ACTIVE.remove(uuid);
                syncVision(event.getServer(), null);
                continue;
            }
            if (player.isDeadOrDying()) {
                end(player, false);
                continue;
            }
            if (DraftMarks.tick(player)) {
                stop(player);
                continue;
            }
            int ticks = ACTIVE.merge(uuid, 1, Integer::sum);

            // Se algo tirou o efeito (/effect clear, outro mod), ele volta: é o que o esconde dos outros
            if (!player.hasEffect(InacabadoRegistry.OUT_OF_DRAFT)) {
                addMarker(player);
            }
            // Só enquanto estiver fora: ao sair ele deixa o ACTIVE e as partículas param de sair
            if (ticks % TRACE_PARTICLE_INTERVAL_TICKS == 0) {
                LagGlitches.traceParticles(player);
            }
            if (ticks >= SAFE_TICKS && (ticks - SAFE_TICKS) % DAMAGE_INTERVAL_TICKS == 0) {
                // 2, 4, 8, 16... (expoente limitado só para não estourar o float)
                int step = Math.min((ticks - SAFE_TICKS) / DAMAGE_INTERVAL_TICKS, 30);
                FLED.restore(player);
                player.hurt(unraveling(player), FIRST_DAMAGE * (1 << step));
            }
        }
    }

    private static DamageSource unraveling(Entity entity) {
        return new DamageSource(entity.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(UNRAVELING));
    }

    // Nada causa dano nele (só o próprio desfazer, o void e o /kill), e ele não causa dano em nada
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().is(UNRAVELING)) {
            // Direto na vida: os corações de absorção não seguram o desfazer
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

    // O que ele mudasse na cópia apareceria no mundo de verdade: sem quebrar, colocar blocos ou pegar itens e XP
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

    // Morrer devolve ao mundo normal mesmo quando outro mod cancela a morte (o Player Revive cancela com prioridade
    // HIGHEST e deixa o jogador sangrando): sem isso ele ficaria caído e invisível, sem ninguém poder reanimá-lo.
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            end(player, false);
        }
    }

    // O efeito e os powers concedidos ficam salvos no jogador. Se ele saiu (ou o servidor caiu) fora do rascunho,
    // limpa tudo ao entrar; depois dá a visão certa (se alguém estiver fora agora, ele não pode vê-lo).
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer joined) {
            joined.removeEffect(InacabadoRegistry.OUT_OF_DRAFT);
            VISION.remove(joined.getUUID());
            powerCommand(joined, "revoke", Vision.OUT);
            powerCommand(joined, "revoke", Vision.LEFT_BEHIND);
            syncVision(joined.server, null);
        }
    }

    // O relógio acima da fome: dentro, os 5s seguros em laranja e depois o vermelho do preço, cheio enquanto ele se
    // desfaz (uma fase longa, de PRICE_CLOCK_TICKS, que na prática não esvazia: o dano dobra a cada segundo); fora, os
    // 20s de recarga em cinza
    private static final int PRICE_CLOCK_TICKS = 20 * 60 * 20;

    public static void syncClock(ServerPlayer player) {
        long now = player.level().getGameTime();
        long safeEnd = 0L;
        long priceEnd = 0L;
        Integer ticks = ACTIVE.get(player.getUUID());
        if (ticks != null) {
            long enteredAt = now - ticks;
            safeEnd = enteredAt + SAFE_TICKS > now ? enteredAt + SAFE_TICKS : 0L;
            priceEnd = enteredAt + SAFE_TICKS + PRICE_CLOCK_TICKS;
        }
        SkillClocks.sync(player, SkillClock.OUT_OF_DRAFT, ReturnTrace.isInacabado(player), safeEnd, SAFE_TICKS,
                priceEnd, PRICE_CLOCK_TICKS, now + COOLDOWN.remaining(player), COOLDOWN_TICKS);
    }

    // Sair do servidor fora do rascunho o devolve ao mundo (sem recarga)
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ACTIVE.remove(player.getUUID());
            DraftMarks.forget(player);
            FLED.forget(player);
            player.removeEffect(InacabadoRegistry.OUT_OF_DRAFT);
            setVision(player, Vision.NORMAL);
            syncVision(player.server, player);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        ACTIVE.clear();
        VISION.clear();
    }
}
