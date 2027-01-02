package com.drigohhh.megusmporigins.weaponmaster;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.weaponmaster.ThrownWeaponEntity;
import com.drigohhh.megusmporigins.inacabado.ParadoxHeart;
import com.drigohhh.megusmporigins.item.weaponmaster.ArsenalWeaponItem;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.weaponmaster.WeaponMasterRegistry;
import com.drigohhh.megusmporigins.skillclock.KeyPress;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.Modifiers;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import com.drigohhh.megusmporigins.util.Sweep;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// "Dull Edge" / "Severing Requiem" (a 3ª tecla do Weapon Master; o poder do NeoOrigins só roda /megusmp_origins_dull_edge).
// 1º Ato, Dull Edge: apertar começa 1s de canalização; depois as armas giram em volta dele por 7s e guardam parte de todo
// dano que ele levaria (a não ser o vazio e o /kill) num medidor (a barra embaixo da mira, DullEdgeClient), até 10
// corações. O medidor conta o dano bruto (como se ele estivesse sem armadura); o dano que ele leva continua reduzido
// pela armadura. Do começo da canalização ao fim dos 7s ele fica com Lentidão III, e o Blade Domain e o arremesso ficam
// travados (as armas estão no Dull Edge). Quanto guarda depende das armas que contam (as livres no rodízio e a da mão,
// que some da mão ao usar): 5 armas guardam 30%, 4 guardam 25%, 3, 20%, 2, 15% e 1, 10%. Levar dano durante a
// canalização a interrompe; depois que a proteção começa, nada a cancela. Recarga: 30s a partir do fim da proteção (15s
// se interrompida).
// 2º Ato, Severing Requiem: o primeiro acerto (golpe ou arremesso) com uma arma do Arsenal depois do 1º Ato abre uma janela
// de WINDOW_TICKS (5s), e todo acerto com elas até lá soma o dano guardado (não ignora armadura). Dentro da janela, um
// clique apressado leva só uma parte, como no dano da arma; o primeiro golpe e os arremessos levam tudo. Quem só foi pego
// pelo golpe em área não leva o dano guardado. O medidor só
// esvazia no fim, mas desde o primeiro golpe já não vale para o Rendezvous (isReleased). Se ele estiver com menos de 5
// corações no primeiro golpe, cura metade do dano causado. Só com o medidor vazio o 1º Ato pode ser usado de novo.
// Na forma do Magnum Opus: Rendezvous (Evoluído) quem faz isso é a Ômega, e até o primeiro golpe depende da recarga de
// ataque. O 1º Ato não funciona: as lâminas viraram a Ômega.
// Regra do vermelho: se a defesa termina com o medidor cheio, o dano guardado passa a ser o maior entre ele e
// (0,5 × corações que faltam) × (0,5 × corações guardados), em pontos de dano (redRule).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class DullEdge {
    private static final int CHANNEL_TICKS = 20;
    private static final int ACTIVE_TICKS = 7 * 20;
    public static final int COOLDOWN_TICKS = 30 * 20;
    private static final int INTERRUPTED_COOLDOWN_TICKS = COOLDOWN_TICKS / 2;
    // 10% com uma arma e mais 5% por arma, até 30% com as cinco
    private static final double BASE_PROTECTION = 0.05;
    private static final double PROTECTION_PER_WEAPON = 0.05;
    private static final float LOW_HEALTH = 10.0f;
    private static final float HEAL_FRACTION = 0.5f;
    // Lentidão III renovada enquanto dura (sobra no máximo meio segundo depois)
    private static final int SLOWNESS_TICKS = 10;
    private static final int SLOWNESS_AMPLIFIER = 2;
    public static final int WINDOW_TICKS = 5 * 20;
    // O medidor no verde (4 corações, em pontos de vida): a cor da barra (DullEdgeClient) e o mínimo para o Rendezvous
    public static final double GREEN = 8.0;
    private static final ResourceLocation BLADES_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "dull_edge_blades_state");

    private static final class Cast {
        final int blades;
        final double protection;
        int ticks;
        boolean active;

        Cast(int blades, double protection) {
            this.blades = blades;
            this.protection = protection;
        }
    }

    // Só no servidor
    private static final Map<UUID, Cast> CASTS = new HashMap<>();
    private static final KeyPress KEY = new KeyPress();
    // A duração da última recarga de cada um (30s ou 15s), para o anel do relógio começar cheio
    private static final Map<UUID, Integer> COOLDOWN_PHASE = new HashMap<>();
    // O golpe que está liberando o medidor neste tick: quem bate → quem apanha (o medidor só esvazia se o golpe entrar)
    private static final Map<UUID, UUID> RELEASING = new HashMap<>();
    // O gameTime em que a janela do Severing Requiem de cada um fecha
    private static final Map<UUID, Long> WINDOWS = PlayerMemory.untilServerStops();

    private DullEdge() {}

    public static boolean isCasting(ServerPlayer player) {
        return CASTS.containsKey(player.getUUID());
    }

    // O Severing Requiem já começou: o dano guardado está saindo nos golpes
    static boolean isReleased(ServerPlayer player) {
        return WINDOWS.containsKey(player.getUUID());
    }

    // Vale nos dois lados: os atributos são sincronizados
    public static double stored(Player player) {
        return player.getAttributeBaseValue(WeaponMasterRegistry.DULL_EDGE_STORED);
    }

    public static int blades(Player player) {
        return (int) player.getAttributeValue(WeaponMasterRegistry.DULL_EDGE_BLADES);
    }

    private static void setStored(ServerPlayer player, double value) {
        AttributeInstance instance = player.getAttribute(WeaponMasterRegistry.DULL_EDGE_STORED);
        if (instance != null) {
            instance.setBaseValue(Math.clamp(value, 0.0, WeaponMasterRegistry.DULL_EDGE_MAX_STORED));
        }
    }

    // ===== 1º Ato =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_dull_edge")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void use(ServerPlayer player) {
        if (!BladeDomain.isWeaponMaster(player) || !KEY.isFresh(player) || isCasting(player)) {
            return;
        }
        boolean form = Rendezvous.isActive(player);
        if (form && !Rendezvous.hasRisen(player)) {
            return;
        }
        if (isReleased(player)) {
            player.displayClientMessage(Component.literal("O Severing Requiem ainda está nos seus golpes"), true);
            return;
        }
        if (stored(player) > 0) {
            player.displayClientMessage(Component.literal("Libere o dano guardado com o Severing Requiem: acerte alguém com "
                    + (form ? "a Ômega" : "uma arma do Blade Domain")), true);
            return;
        }
        if (form) {
            player.displayClientMessage(Component.literal("Suas lâminas se tornaram a Ômega: não há o que erguer"), true);
            return;
        }
        long remaining = player.getData(WeaponMasterRegistry.DULL_EDGE_COOLDOWN_END) - player.server.overworld().getGameTime();
        if (remaining > 0) {
            player.displayClientMessage(Component.literal("Dull Edge em recarga (" + (remaining + 19) / 20 + "s)"), true);
            return;
        }
        Set<Arsenal> blades = EnumSet.noneOf(Arsenal.class);
        for (Arsenal weapon : Arsenal.values()) {
            BladeDomain.State state = BladeDomain.state(player, weapon);
            if (state == BladeDomain.State.AVAILABLE || state == BladeDomain.State.IN_HAND) {
                blades.add(weapon);
            }
        }
        if (blades.isEmpty()) {
            player.displayClientMessage(Component.literal("Nenhuma arma disponível para o Dull Edge"), true);
            return;
        }
        // A arma da mão vai para o Dull Edge
        BladeDomain.store(player, false);
        int mask = 0;
        for (Arsenal weapon : blades) {
            mask |= weapon.bit();
        }
        CASTS.put(player.getUUID(), new Cast(mask, BASE_PROTECTION + PROTECTION_PER_WEAPON * blades.size()));
        holdSlowness(player);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 1.0f, 0.8f);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        RELEASING.clear();
        MinecraftServer server = event.getServer();
        if (!WINDOWS.isEmpty()) {
            tickWindows(server);
        }
        if (CASTS.isEmpty()) {
            return;
        }
        for (Iterator<Map.Entry<UUID, Cast>> it = CASTS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Cast> entry = it.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            Cast cast = entry.getValue();
            if (player == null) {
                it.remove();
                continue;
            }
            holdSlowness(player);
            cast.ticks++;
            if (!cast.active) {
                channelParticles(player);
                if (cast.ticks >= CHANNEL_TICKS) {
                    activate(player, cast);
                }
            } else if (cast.ticks >= ACTIVE_TICKS) {
                it.remove();
                redRule(player);
                end(player, COOLDOWN_TICKS);
            }
        }
    }

    private static void tickWindows(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        for (Map.Entry<UUID, Long> entry : List.copyOf(WINDOWS.entrySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player != null && now >= entry.getValue()) {
                closeWindow(player);
            }
        }
    }

    // A janela do Severing Requiem acabou (o tempo dela ou a forma): o medidor esvazia. Sem janela aberta, nada muda
    static void closeWindow(ServerPlayer player) {
        if (WINDOWS.remove(player.getUUID()) != null) {
            setStored(player, 0.0);
        }
    }

    // Ele caiu no meio do 1º Ato (Rendezvous): a defesa acaba ali, com a recarga cheia
    static void interrupt(ServerPlayer player) {
        if (CASTS.remove(player.getUUID()) != null) {
            end(player, COOLDOWN_TICKS);
        }
    }

    private static void activate(ServerPlayer player, Cast cast) {
        cast.active = true;
        cast.ticks = 0;
        showBlades(player, cast.blades);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.TRIDENT_RIPTIDE_3.value(), SoundSource.PLAYERS, 1.0f, 1.2f);
        player.displayClientMessage(Component.literal("Dull Edge: " + Math.round(cast.protection * 100) + "% do dano vai para o medidor")
                .withStyle(ChatFormatting.GRAY), true);
    }

    // A regra do vermelho, no fim da defesa: com o medidor cheio (vermelho), o Severing Requiem soma
    // (0,5 × corações que faltam) × (0,5 × corações guardados) pontos de dano, se isso passar do que está guardado.
    // Ex.: com 6 de 10 corações, 2 × 5 = 10 (menos que os 20 guardados: ficam os 20); com 1 coração, 4,5 × 5 = 22,5
    private static void redRule(ServerPlayer player) {
        double stored = stored(player);
        if (stored < WeaponMasterRegistry.DULL_EDGE_MAX_STORED) {
            return;
        }
        double missingHearts = Math.max(0.0, player.getMaxHealth() - player.getHealth()) / 2.0;
        double red = (0.5 * missingHearts) * (0.5 * stored / 2.0);
        AttributeInstance instance = player.getAttribute(WeaponMasterRegistry.DULL_EDGE_STORED);
        if (red > stored && instance != null) {
            instance.setBaseValue(red);
            player.displayClientMessage(Component.literal("Medidor no vermelho: o Severing Requiem vai somar "
                    + String.format(Locale.forLanguageTag("pt-BR"), "%.1f", red) + " de dano").withStyle(ChatFormatting.RED), true);
        }
    }

    // Acabou a proteção ou a canalização foi interrompida: a Lentidão e as lâminas somem e a recarga começa
    private static void end(ServerPlayer player, int cooldownTicks) {
        showBlades(player, 0);
        MobEffectInstance slowness = player.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        if (slowness != null && slowness.getAmplifier() == SLOWNESS_AMPLIFIER && slowness.getDuration() <= SLOWNESS_TICKS) {
            player.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        }
        player.setData(WeaponMasterRegistry.DULL_EDGE_COOLDOWN_END, player.server.overworld().getGameTime() + cooldownTicks);
        COOLDOWN_PHASE.put(player.getUUID(), cooldownTicks);
    }

    // O relógio acima da fome (o da 3ª tecla): a canalização e os 7s de proteção em laranja e depois a recarga em cinza
    // (30s, ou 15s se interrompida). O medidor continua embaixo da mira (DullEdgeClient). A janela do Severing Requiem
    // também aparece aqui, em laranja, por cima da recarga que estiver correndo.
    public static void syncClock(ServerPlayer player) {
        boolean weaponMaster = BladeDomain.isWeaponMaster(player);
        long now = player.server.overworld().getGameTime();
        long activeEnd = WINDOWS.getOrDefault(player.getUUID(), 0L);
        int activeTicks = activeEnd > 0L ? WINDOW_TICKS : CHANNEL_TICKS + ACTIVE_TICKS;
        Cast cast = CASTS.get(player.getUUID());
        if (cast != null) {
            int left = cast.active ? ACTIVE_TICKS - cast.ticks : CHANNEL_TICKS - cast.ticks + ACTIVE_TICKS;
            activeEnd = now + Math.max(1, left);
        }
        long cooldownEnd = 0L;
        if (weaponMaster) {
            cooldownEnd = player.getData(WeaponMasterRegistry.DULL_EDGE_COOLDOWN_END);
        }
        SkillClocks.sync(player, SkillClock.DULL_EDGE, weaponMaster, activeEnd, activeTicks, 0L, 0,
                cooldownEnd, COOLDOWN_PHASE.getOrDefault(player.getUUID(), COOLDOWN_TICKS));
    }

    private static void holdSlowness(ServerPlayer player) {
        MobEffectInstance current = player.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        if (current == null || current.getAmplifier() < SLOWNESS_AMPLIFIER
                || (current.getAmplifier() == SLOWNESS_AMPLIFIER && current.getDuration() < SLOWNESS_TICKS / 2)) {
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SLOWNESS_TICKS, SLOWNESS_AMPLIFIER, false, false, true));
        }
    }

    private static void channelParticles(ServerPlayer player) {
        ((ServerLevel) player.level()).sendParticles(ParticleTypes.ENCHANTED_HIT,
                player.getX(), player.getY() + 1.0, player.getZ(), 3, 0.6, 0.5, 0.6, 0.05);
    }

    // As armas girando em volta dele (um bit por arma): na proteção e na queda do Rendezvous
    static void showBlades(ServerPlayer player, int mask) {
        Modifiers.setOrRemove(player, WeaponMasterRegistry.DULL_EDGE_BLADES, BLADES_ID, mask, AttributeModifier.Operation.ADD_VALUE);
    }

    // Durante a proteção, a parte da proteção (10% a 30%) sai do dano que ele leva e vai para o medidor. O medidor conta
    // o dano bruto, como se ele estivesse sem armadura (antes da armadura, dos encantamentos de proteção e da
    // Resistência); o dano que ele leva continua reduzido por eles. Ex.: 9 de dano, 30% de proteção e armadura que
    // corta 70%: o medidor ganha 2,7 e ele leva 1,89 (2,7 menos 30%). LOWEST: depois dos outros mods, antes da absorção.
    // O Dano Existencial do Inacabado passa direto: ele não pode ser guardado para ser devolvido
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamagePre(LivingDamageEvent.Pre event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || event.getSource().is(ParadoxHeart.EXISTENTIAL)) {
            return;
        }
        Cast cast = CASTS.get(player.getUUID());
        if (cast == null || !cast.active) {
            return;
        }
        DamageContainer container = event.getContainer();
        float raw = event.getNewDamage() + container.getReduction(DamageContainer.Reduction.ARMOR)
                + container.getReduction(DamageContainer.Reduction.ENCHANTMENTS)
                + container.getReduction(DamageContainer.Reduction.MOB_EFFECTS);
        if (raw <= 0) {
            return;
        }
        event.setNewDamage((float) (event.getNewDamage() * (1.0 - cast.protection)));
        setStored(player, stored(player) + raw * cast.protection);
    }

    // Levar dano durante a canalização a interrompe (com metade da recarga)
    @SubscribeEvent
    public static void onDamagePost(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player
                && (event.getNewDamage() > 0 || event.getReduction(DamageContainer.Reduction.ABSORPTION) > 0)) {
            Cast cast = CASTS.get(player.getUUID());
            if (cast != null && !cast.active) {
                CASTS.remove(player.getUUID());
                end(player, INTERRUPTED_COOLDOWN_TICKS);
                player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.SHIELD_BREAK, SoundSource.PLAYERS, 0.8f, 1.2f);
                player.displayClientMessage(Component.literal("Um golpe interrompeu o Dull Edge").withStyle(ChatFormatting.GRAY), true);
            }
        }
        released(event);
    }

    // ===== 2º Ato =====

    // Os acertos com uma arma do Arsenal depois do 1º Ato levam o dano guardado junto (antes da armadura)
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        DamageSource source = event.getSource();
        if (!(source.getEntity() instanceof ServerPlayer attacker) || attacker == event.getEntity()
                || stored(attacker) <= 0 || isCasting(attacker) || !isArsenalHit(source, attacker)
                || Sweep.isSwept(attacker, event.getEntity(), source) || MediadorAllies.isAlly(attacker, event.getEntity())) {
            return;
        }
        boolean byCharge = source.getDirectEntity() == attacker && (isReleased(attacker) || isOmegaHit(attacker));
        event.setAmount(event.getAmount() + (float) stored(attacker) * (byCharge ? Omega.chargeFactor(attacker) : 1.0f));
        RELEASING.put(attacker.getUUID(), event.getEntity().getUUID());
    }

    private static boolean isArsenalHit(DamageSource source, ServerPlayer attacker) {
        return source.getDirectEntity() instanceof ThrownWeaponEntity
                || (source.is(DamageTypes.PLAYER_ATTACK) && source.getDirectEntity() == attacker
                && (attacker.getMainHandItem().getItem() instanceof ArsenalWeaponItem || isOmegaHit(attacker)));
    }

    private static boolean isOmegaHit(ServerPlayer attacker) {
        return Omega.isHeld(attacker) && Rendezvous.hasRisen(attacker);
    }

    // O golpe entrou: o primeiro abre a janela e, com menos de 5 corações, ele cura metade do dano causado
    private static void released(LivingDamageEvent.Post event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer attacker)
                || !event.getEntity().getUUID().equals(RELEASING.get(attacker.getUUID()))) {
            return;
        }
        RELEASING.remove(attacker.getUUID());
        boolean first = WINDOWS.putIfAbsent(attacker.getUUID(), attacker.server.overworld().getGameTime() + WINDOW_TICKS) == null;
        if (first && attacker.getHealth() < LOW_HEALTH) {
            attacker.heal(event.getNewDamage() * HEAL_FRACTION);
        }
        ServerLevel level = attacker.serverLevel();
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, event.getEntity().getX(), event.getEntity().getY(0.5),
                event.getEntity().getZ(), 3, 0.4, 0.3, 0.4, 0.0);
        level.playSound(null, attacker.getX(), attacker.getY(), attacker.getZ(),
                SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0f, 0.6f);
        if (first) {
            attacker.displayClientMessage(Component.literal("Severing Requiem! " + WINDOW_TICKS / 20
                    + "s com o dano guardado em cada golpe").withStyle(ChatFormatting.RED), true);
        }
    }

    // ===== Saída e desligamento =====

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && CASTS.remove(player.getUUID()) != null) {
            showBlades(player, 0);
        }
    }

    // O valor base dos atributos passa para o jogador que renasce: o dano guardado se perde na morte
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (event.isWasDeath() && event.getEntity() instanceof ServerPlayer player) {
            closeWindow(player);
            setStored(player, 0.0);
        }
    }

    // Sair no meio conta como usar até o fim (a recarga cheia, e o medidor vazio se o Severing Requiem já tinha começado)
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            closeWindow(player);
            if (CASTS.remove(player.getUUID()) != null) {
                end(player, COOLDOWN_TICKS);
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        CASTS.clear();
        RELEASING.clear();
    }
}
