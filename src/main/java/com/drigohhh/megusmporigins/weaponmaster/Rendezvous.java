package com.drigohhh.megusmporigins.weaponmaster;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.combat.InCombat;
import com.drigohhh.megusmporigins.compat.PlayerReviveCompat;
import com.drigohhh.megusmporigins.darkslayer.DarkSlayer;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.phantomfantasia.Psychosis;
import com.drigohhh.megusmporigins.registry.weaponmaster.WeaponMasterRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.skyborn.Stun;
import com.drigohhh.megusmporigins.util.Modifiers;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Magnum Opus: Rendezvous, a segunda chance do Weapon Master Evoluído (passiva):
// - Morrer com o medidor do Dull Edge no verde ou acima (DullEdge.GREEN) não mata: totens vêm antes (o vanilla os gasta
//   antes do evento de morte), e o vazio e o /kill matam de vez. O medidor continua como estava. Depois do primeiro golpe
//   do Severing Requiem ele já conta como gasto, mesmo antes de esvaziar (DullEdge.isReleased).
// - A queda: FREEZE_TICKS (3s) parado no lugar (Stun), sem levar dano, com a skin em preto e branco para todos
//   (RendezvousClient) e a tela dele também (OutOfDraftView). Na hora em que ele cai, os inimigos a FEAR_RADIUS blocos
//   ficam com Medo por 3s: Escuridão com o coração do Warden, Lentidão II e Fome III. As cinco armas giram em volta dele e
//   se estilhaçam uma a uma.
// - A forma: FORM_TICKS (1 min), de vida cheia, com a Ômega na mão (Omega). Nela o Blade Domain dá lugar ao Irreverence
//   and Opposition (Irreverence, a mesma tecla), o Non-ending Arsenal ao Vaultbreaker (Vaultbreaker, passiva), o 1º Ato do
//   Dull Edge fica sem lâminas e o Severing Requiem sai nos golpes da Ômega (DullEdge).
// - Recarga: COOLDOWN_TICKS (5 min) a partir do fim da forma, salva com o jogador. Morrer na forma é morrer. Sair do jogo
//   acaba com ela.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Rendezvous {
    private static final int FREEZE_TICKS = 3 * 20;
    private static final int FORM_TICKS = 60 * 20;
    private static final int COOLDOWN_TICKS = 5 * 60 * 20;
    // A recarga já vai salva na queda, contando com a forma inteira: o servidor pode cair no meio
    public static final int LONGEST_TICKS = FREEZE_TICKS + FORM_TICKS + COOLDOWN_TICKS;
    private static final double FEAR_RADIUS = 10.0;
    private static final int FEAR_TICKS = 3 * 20;
    private static final int HEARTBEAT_TICKS = 15;
    // As armas giram inteiras no primeiro segundo e depois quebram uma a uma, a última pouco antes de a Ômega surgir
    private static final int FIRST_BREAK = 20;
    private static final int BREAK_INTERVAL = 8;
    private static final int WARNING_TICKS = 5 * 20;

    // As cores da Ômega
    static final DustParticleOptions CYAN = new DustParticleOptions(new Vector3f(0.11f, 0.94f, 0.91f), 1.0f);
    static final DustParticleOptions PURPLE = new DustParticleOptions(new Vector3f(0.42f, 0.33f, 0.65f), 1.1f);

    // O estado que os clientes veem (o atributo megusmp_origins:rendezvous)
    private static final int NONE = 0;
    private static final int FROZEN = 1;
    private static final int RISEN = 2;
    static final int LEAPING = 3;
    static final int SLAMMING = 4;
    private static final ResourceLocation STATE_ID = MeguSMPOrigins.id("rendezvous_state");

    private static final class Opus {
        final long frozenUntil;
        final Set<UUID> afraid = new HashSet<>();
        boolean risen;
        long formUntil;

        Opus(long frozenUntil) {
            this.frozenUntil = frozenUntil;
        }
    }

    // Só no servidor
    private static final Map<UUID, Opus> ACTIVE = PlayerMemory.untilServerStops();

    private Rendezvous() {}

    // ===== API =====

    public static boolean isEvolved(Player player) {
        return player.getAttributeValue(WeaponMasterRegistry.WEAPON_MASTER_EVOLVED) > 0;
    }

    // Valem nos dois lados: o atributo é sincronizado
    private static int state(Player player) {
        return player.getAttributes().hasAttribute(WeaponMasterRegistry.RENDEZVOUS)
                ? (int) Math.round(player.getAttributeValue(WeaponMasterRegistry.RENDEZVOUS)) : NONE;
    }

    public static boolean isFrozen(Player player) {
        return state(player) == FROZEN;
    }

    public static boolean isInForm(Player player) {
        return state(player) >= RISEN;
    }

    public static boolean isLeaping(Player player) {
        return state(player) == LEAPING;
    }

    public static boolean isSlamming(Player player) {
        return state(player) == SLAMMING;
    }

    // Só no servidor: parado ou na forma
    static boolean isActive(ServerPlayer player) {
        return ACTIVE.containsKey(player.getUUID());
    }

    static boolean hasRisen(ServerPlayer player) {
        Opus opus = ACTIVE.get(player.getUUID());
        return opus != null && opus.risen;
    }

    static long formEnd(ServerPlayer player) {
        Opus opus = ACTIVE.get(player.getUUID());
        return opus == null ? 0L : opus.formUntil;
    }

    private static void showState(ServerPlayer player, int state) {
        Modifiers.setOrRemove(player, WeaponMasterRegistry.RENDEZVOUS, STATE_ID, state, AttributeModifier.Operation.ADD_VALUE);
    }

    // ===== O golpe que mataria =====

    // HIGHEST: antes de o PlayerRevive (registrado depois) deixá-lo caído. Na forma, a morte vale: a Ômega devolve o item
    // do lugar dela antes dos drops
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (isActive(player)) {
            end(player);
        } else if (refusesToFall(player, event.getSource())) {
            event.setCanceled(true);
            fall(player);
        }
    }

    private static boolean refusesToFall(ServerPlayer player, DamageSource source) {
        return isEvolved(player) && DullEdge.stored(player) >= DullEdge.GREEN && !DullEdge.isReleased(player) && !player.isSpectator()
                && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && !source.is(PlayerReviveCompat.BLED_TO_DEATH)
                && !source.is(InCombat.COMBAT_LOG) && !PlayerReviveCompat.isDowned(player) && !Psychosis.isInPsychosis(player)
                && player.getData(WeaponMasterRegistry.RENDEZVOUS_COOLDOWN_END) <= player.level().getGameTime();
    }

    // Parado, nada o machuca
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && isActive(player) && !hasRisen(player)
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setCanceled(true);
        }
    }

    // ===== A queda =====

    private static void fall(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        player.setHealth(1.0f);
        player.closeContainer();
        player.stopRiding();
        player.stopFallFlying();
        if (player.isSleeping()) {
            player.stopSleeping();
        }
        cleanse(player);
        DullEdge.interrupt(player);
        BladeDomain.shatter(player);

        Opus opus = new Opus(now + FREEZE_TICKS);
        ACTIVE.put(player.getUUID(), opus);
        player.setData(WeaponMasterRegistry.RENDEZVOUS_COOLDOWN_END, now + LONGEST_TICKS);
        showState(player, FROZEN);
        Stun.apply(player, FREEZE_TICKS, true);
        DullEdge.showBlades(player, Arsenal.ALL);
        fear(player, opus);

        ParticleBatch batch = new ParticleBatch(level);
        double y = player.getY() + player.getBbHeight() * 0.5;
        batch.add(ParticleTypes.ASH, player.getX(), y, player.getZ(), 60, 0.5, 0.8, 0.5, 0.0);
        batch.add(ParticleTypes.LARGE_SMOKE, player.getX(), player.getY() + 0.4, player.getZ(), 16, 0.4, 0.2, 0.4, 0.02);
        batch.send();
        DarkSlayer.sound(level, player.position(), SoundEvents.BEACON_DEACTIVATE, 1.5f, 0.5f);
        DarkSlayer.sound(level, player.position(), SoundEvents.WARDEN_SONIC_CHARGE, 1.5f, 0.6f);
        player.displayClientMessage(Component.literal("Ainda não: falta uma luta de verdade").withStyle(ChatFormatting.GRAY), true);
    }

    // O fogo e os efeitos ruins ficam para trás
    private static void cleanse(ServerPlayer player) {
        player.clearFire();
        for (MobEffectInstance effect : List.copyOf(player.getActiveEffects())) {
            if (effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
                player.removeEffect(effect.getEffect());
            }
        }
    }

    private static void fear(ServerPlayer player, Opus opus) {
        for (LivingEntity foe : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(FEAR_RADIUS),
                living -> living.distanceToSqr(player) <= FEAR_RADIUS * FEAR_RADIUS && MediadorAllies.isHarmableFoe(player, living))) {
            foe.addEffect(new MobEffectInstance(MobEffects.DARKNESS, FEAR_TICKS, 0), player);
            foe.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, FEAR_TICKS, 1), player);
            foe.addEffect(new MobEffectInstance(MobEffects.HUNGER, FEAR_TICKS, 2), player);
            if (foe instanceof ServerPlayer) {
                opus.afraid.add(foe.getUUID());
            }
        }
    }

    private static void tickFrozen(ServerPlayer player, Opus opus) {
        long left = opus.frozenUntil - player.level().getGameTime();
        if (left <= 0L) {
            rise(player, opus);
            return;
        }
        int elapsed = (int) (FREEZE_TICKS - left);
        if (elapsed % HEARTBEAT_TICKS == 1) {
            heartbeat(player);
            for (UUID id : opus.afraid) {
                ServerPlayer foe = player.server.getPlayerList().getPlayer(id);
                if (foe != null) {
                    heartbeat(foe);
                }
            }
        }
        // O que resta das armas: um bit a menos a cada uma que quebra
        int broken = elapsed < FIRST_BREAK ? 0 : Math.min(Arsenal.values().length, (elapsed - FIRST_BREAK) / BREAK_INTERVAL + 1);
        DullEdge.showBlades(player, Arsenal.ALL & -(1 << broken));
        if (elapsed >= FIRST_BREAK && (elapsed - FIRST_BREAK) % BREAK_INTERVAL == 0
                && elapsed < FIRST_BREAK + BREAK_INTERVAL * Arsenal.values().length) {
            shatter(player, Arsenal.byIndex(broken - 1), elapsed);
        }
    }

    private static void heartbeat(ServerPlayer player) {
        player.playNotifySound(SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 3.0f, 0.9f);
    }

    // Uma das armas vira cacos, e eles voam para a mão dele
    private static void shatter(ServerPlayer player, Arsenal weapon, int elapsed) {
        ServerLevel level = player.serverLevel();
        ItemParticleOption shards = new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(weapon.item()));
        double angle = elapsed * 1.9;
        // Abaixo dos olhos: um caco colado na câmera cobriria a tela
        Vec3 at = player.position().add(Math.cos(angle) * 1.1, 0.9, Math.sin(angle) * 1.1);
        Vec3 toward = player.position().add(0.0, 0.7, 0.0).subtract(at);
        ParticleBatch batch = new ParticleBatch(level);
        batch.add(shards, at.x, at.y, at.z, 16, 0.15, 0.3, 0.15, 0.06);
        for (int i = 0; i < 10; i++) {
            batch.add(shards, at.x, at.y + (level.random.nextDouble() - 0.5) * 0.6, at.z, 0, toward.x, toward.y + 0.2, toward.z, 0.2);
        }
        batch.send();
        DarkSlayer.sound(level, at, SoundEvents.GLASS_BREAK, 1.2f, 0.6f + 0.1f * weapon.ordinal());
        DarkSlayer.sound(level, at, SoundEvents.ITEM_BREAK, 1.0f, 0.5f + 0.1f * weapon.ordinal());
    }

    // ===== A forma =====

    private static void rise(ServerPlayer player, Opus opus) {
        ServerLevel level = player.serverLevel();
        opus.risen = true;
        opus.formUntil = level.getGameTime() + FORM_TICKS;
        Stun.release(player);
        DullEdge.showBlades(player, 0);
        showState(player, RISEN);
        cleanse(player);
        player.resetFallDistance();
        player.setHealth(player.getMaxHealth());
        Vaultbreaker.clear(player);
        Omega.draw(player);

        ParticleBatch batch = new ParticleBatch(level);
        batch.add(ParticleTypes.SOUL_FIRE_FLAME, player.getX(), player.getY() + 0.5, player.getZ(), 30, 0.3, 0.25, 0.3, 0.12);
        for (int i = 0; i < 40; i++) {
            double angle = i * Mth.TWO_PI / 40;
            batch.add(i % 2 == 0 ? CYAN : PURPLE, player.getX() + Math.cos(angle) * 1.6, player.getY() + 0.2,
                    player.getZ() + Math.sin(angle) * 1.6, 2, 0.1, 0.2, 0.1, 0.0);
            batch.add(ParticleTypes.SOUL_FIRE_FLAME, player.getX(), player.getY() + 0.15, player.getZ(), 0,
                    Math.cos(angle), 0.05, Math.sin(angle), 0.4);
        }
        batch.send();
        DarkSlayer.sound(level, player.position(), SoundEvents.WARDEN_ROAR, 1.5f, 1.3f);
        DarkSlayer.sound(level, player.position(), SoundEvents.MACE_SMASH_GROUND_HEAVY, 1.5f, 0.6f);
        DarkSlayer.sound(level, player.position(), SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, 1.5f, 0.6f);
    }

    private static void tickForm(ServerPlayer player, Opus opus) {
        long left = opus.formUntil - player.level().getGameTime();
        if (left <= 0L) {
            end(player);
            ServerLevel level = player.serverLevel();
            ItemParticleOption shards = new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(WeaponMasterRegistry.OMEGA.get()));
            level.sendParticles(shards, player.getX(), player.getY() + 1.1, player.getZ(), 40, 0.4, 0.5, 0.4, 0.1);
            DarkSlayer.sound(level, player.position(), SoundEvents.GLASS_BREAK, 1.2f, 0.5f);
            DarkSlayer.sound(level, player.position(), SoundEvents.ITEM_BREAK, 1.2f, 0.5f);
            player.displayClientMessage(Component.literal("A Ômega volta a ser cacos").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        Irreverence.tick(player);
        showState(player, Irreverence.isSlamming(player) ? SLAMMING : Irreverence.isInTheAir(player) ? LEAPING : RISEN);
        Omega.keep(player);
        Vaultbreaker.tick(player);
        if (left <= WARNING_TICKS && left % 20 == 0) {
            heartbeat(player);
        }
    }

    // Acabou (o tempo, a morte, a saída ou a evolução): a Ômega some, as armas voltam inteiras e a recarga começa
    private static void end(ServerPlayer player) {
        Opus opus = ACTIVE.remove(player.getUUID());
        if (opus == null) {
            return;
        }
        if (!opus.risen) {
            Stun.release(player);
            DullEdge.showBlades(player, 0);
        }
        Irreverence.stop(player);
        DullEdge.closeWindow(player);
        Vaultbreaker.clear(player);
        Omega.remove(player);
        BladeDomain.renew(player);
        showState(player, NONE);
        player.setData(WeaponMasterRegistry.RENDEZVOUS_COOLDOWN_END, player.level().getGameTime() + COOLDOWN_TICKS);
    }

    // ===== A cada tick =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Opus opus = ACTIVE.get(player.getUUID());
        if (opus == null) {
            return;
        }
        if (!player.isAlive() || player.isSpectator() || !isEvolved(player)) {
            end(player);
        } else if (opus.risen) {
            tickForm(player, opus);
        } else {
            tickFrozen(player, opus);
        }
    }

    // Os 3s parado, o minuto da forma e depois a recarga
    public static void syncClock(ServerPlayer player) {
        Opus opus = ACTIVE.get(player.getUUID());
        long activeEnd = opus == null ? 0L : opus.risen ? opus.formUntil : opus.frozenUntil;
        int activeTicks = opus != null && opus.risen ? FORM_TICKS : FREEZE_TICKS;
        SkillClocks.sync(player, SkillClock.RENDEZVOUS, isEvolved(player), activeEnd, activeTicks, 0L, 0,
                player.getData(WeaponMasterRegistry.RENDEZVOUS_COOLDOWN_END), COOLDOWN_TICKS);
    }

    // ===== Saída =====

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            end(player);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            end(player);
        }
    }
}
