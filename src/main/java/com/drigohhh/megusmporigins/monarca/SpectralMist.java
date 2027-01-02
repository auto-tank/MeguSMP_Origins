package com.drigohhh.megusmporigins.monarca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.compat.PlayerReviveCompat;
import com.drigohhh.megusmporigins.darkslayer.DarkSlayer;
import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.Modifiers;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.List;
import java.util.Map;
import java.util.UUID;

// Spectral Mist, a 4ª habilidade do Monarca Espectral Evoluído (o poder do NeoOrigins só roda
// /megusmp_origins_spectral_mist): ele veste as próprias bestas.
// - Precisa da Barra de Névoa (MistBar) cheia e de pelo menos uma besta em campo. Canaliza por 1,5s, lento, com as almas
//   das bestas indo até ele (golpes não interrompem); no fim todas as bestas em campo somem e a barra zera. Se nenhuma
//   sobrou até lá, nada é gasto.
// - A forma: a armadura espectral (SpectralArmorLayer, só o visual) e a Mimicry na mão (Mimicry), com Força e Resistência
//   conforme as bestas absorvidas: 1 ou 2, nível I; 3 ou 4, nível II; 5 ou 6, nível III. Nela ele não convoca bestas.
// - Sem tempo máximo: dura enquanto ele mesmo causar dano. IDLE_TICKS (10s) sem ferir ninguém (aliados e suportes de
//   armadura não contam) e a forma se desfaz: Fraqueza II, Lentidão II e nenhuma besta por WEAK_TICKS (45s). O tempo fica
//   parado enquanto ele encanta a Mimicry numa bigorna ou pedra de amolar.
// - Apertar de novo na forma: o Great Split: Horizontal (GreatSplit), ou saca a Mimicry, se ela estiver guardada.
// Sair do jogo na forma conta como perdê-la (a fraqueza vai com ele). Morrer, deixar a evolução ou o servidor fechar
// acaba com ela sem o castigo. Trocar de dimensão não muda nada.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class SpectralMist {
    private static final int CHANNEL_TICKS = 30;
    private static final double CHANNEL_SLOW = -0.6;
    public static final int IDLE_TICKS = 10 * 20;
    public static final int WEAK_TICKS = 45 * 20;
    private static final int WEAK_AMPLIFIER = 1;
    private static final int REFRESH_TICKS = 20;
    private static final int BUFF_TICKS = 40;
    // O coração dele avisa nos últimos 3s sem causar dano
    private static final int WARNING_TICKS = 3 * 20;
    private static final String NAME = "Spectral Mist";

    private static final ResourceLocation ARMOR_ID = MeguSMPOrigins.id("spectral_armor");
    private static final ResourceLocation CHANNEL_ID = MeguSMPOrigins.id("spectral_mist_channel");

    private static final class Form {
        final int absorbed;
        // gameTime do último dano que ele causou
        long lastDamage;

        Form(int absorbed, long now) {
            this.absorbed = absorbed;
            this.lastDamage = now;
        }
    }

    // Só no servidor: o gameTime em que a canalização de cada um termina, e quem está na forma
    private static final Map<UUID, Long> CHANNELS = PlayerMemory.untilServerStops();
    private static final Map<UUID, Form> FORMS = PlayerMemory.untilServerStops();

    private SpectralMist() {}

    // ===== API =====

    // As bestas absorvidas na armadura (0 = fora da forma). Vale nos dois lados: o atributo é sincronizado
    public static int absorbed(Player player) {
        return player.getAttributes().hasAttribute(MonarcaRegistry.SPECTRAL_ARMOR)
                ? (int) Math.round(player.getAttributeValue(MonarcaRegistry.SPECTRAL_ARMOR)) : 0;
    }

    public static boolean isInForm(Player player) {
        return absorbed(player) > 0;
    }

    // Só no servidor: o estado de verdade, que o atributo só espelha para os clientes
    static boolean isActive(Player player) {
        return FORMS.containsKey(player.getUUID());
    }

    // Canalizando, na forma ou enfraquecido: a barra não enche e as bestas não vêm
    public static boolean isSpent(ServerPlayer player) {
        return CHANNELS.containsKey(player.getUUID()) || FORMS.containsKey(player.getUUID()) || weakLeft(player) > 0L;
    }

    // Se ele não pode convocar bestas agora, avisa o porquê (chamado pelo Spectres)
    public static boolean refuseSummon(ServerPlayer player) {
        if (!isSpent(player)) {
            return false;
        }
        boolean weak = weakLeft(player) > 0L;
        player.displayClientMessage(Component.literal(weak ? "Você está fraco demais para convocar suas bestas ("
                + seconds(weakLeft(player)) + "s)" : "Suas bestas estão presas à sua armadura")
                .withStyle(ChatFormatting.GRAY), true);
        return true;
    }

    // Ele causou dano (chamado pelo MistBar): a forma ganha mais IDLE_TICKS
    static void keepForm(ServerPlayer player) {
        Form form = FORMS.get(player.getUUID());
        if (form != null) {
            form.lastDamage = player.level().getGameTime();
        }
    }

    private static long weakLeft(ServerPlayer player) {
        return player.hasData(MonarcaRegistry.MIST_WEAK_END)
                ? Math.max(0L, player.getData(MonarcaRegistry.MIST_WEAK_END) - player.level().getGameTime()) : 0L;
    }

    private static long seconds(long ticks) {
        return (ticks + 19) / 20;
    }

    // ===== A tecla =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_spectral_mist")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    press(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void press(ServerPlayer player) {
        if (!MistBar.isEvolved(player) || !SkillClocks.freshPress(player, SkillClock.SPECTRAL_MIST) || !canAct(player)
                || CHANNELS.containsKey(player.getUUID())) {
            return;
        }
        Form form = FORMS.get(player.getUUID());
        if (form != null) {
            if (Mimicry.isDrawn(player)) {
                GreatSplit.use(player, form.absorbed);
            } else {
                Mimicry.toggle(player);
            }
            return;
        }
        long weak = weakLeft(player);
        if (weak > 0L) {
            refuse(player, "Suas forças ainda não voltaram (" + seconds(weak) + "s)");
        } else if (MistBar.mist(player) < MistBar.MAX) {
            refuse(player, "Névoa insuficiente (" + (int) MistBar.mist(player) + "%)");
        } else if (Spectres.countBeasts(player) == 0) {
            refuse(player, "Nenhuma besta em campo para absorver");
        } else {
            startChannel(player);
        }
    }

    private static void refuse(ServerPlayer player, String why) {
        player.displayClientMessage(Component.literal(why).withStyle(ChatFormatting.GRAY), true);
    }

    private static boolean canAct(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && !PlayerReviveCompat.isDowned(player);
    }

    // ===== A canalização =====

    private static void startChannel(ServerPlayer player) {
        CHANNELS.put(player.getUUID(), player.level().getGameTime() + CHANNEL_TICKS);
        Modifiers.set(player, Attributes.MOVEMENT_SPEED, CHANNEL_ID, CHANNEL_SLOW, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        ServerLevel level = player.serverLevel();
        DarkSlayer.sound(level, player.position(), SoundEvents.WARDEN_SONIC_CHARGE, 1.2f, 1.2f);
        DarkSlayer.sound(level, player.position(), SoundEvents.SOUL_ESCAPE.value(), 2.0f, 0.5f);
        player.displayClientMessage(Component.literal("Suas bestas voltam para você...").withStyle(ChatFormatting.AQUA), true);
    }

    private static void stopChannel(ServerPlayer player) {
        if (CHANNELS.remove(player.getUUID()) != null) {
            Modifiers.remove(player, Attributes.MOVEMENT_SPEED, CHANNEL_ID);
        }
    }

    private static void tickChannel(ServerPlayer player, long end) {
        if (!canAct(player) || !MistBar.isEvolved(player)) {
            stopChannel(player);
            return;
        }
        ServerLevel level = player.serverLevel();
        Vec3 chest = player.position().add(0.0, player.getBbHeight() * 0.6, 0.0);
        ParticleBatch batch = new ParticleBatch(level);
        // As almas saem de cada besta na direção dele
        for (Mob beast : Spectres.spectresOf(player)) {
            Vec3 from = beast.position().add((level.random.nextDouble() - 0.5) * beast.getBbWidth(),
                    beast.getBbHeight() * level.random.nextDouble(), (level.random.nextDouble() - 0.5) * beast.getBbWidth());
            Vec3 toward = chest.subtract(from);
            double speed = Math.min(0.6, toward.length() / 12.0);
            toward = toward.normalize();
            batch.add(ParticleTypes.SOUL, from.x, from.y, from.z, 0, toward.x, toward.y, toward.z, speed);
            batch.add(ParticleTypes.SOUL_FIRE_FLAME, from.x, from.y, from.z, 0, toward.x, toward.y, toward.z, speed);
        }
        // E a névoa fecha em volta dele, cada vez mais perto
        double radius = 0.5 + 2.0 * Math.max(0L, end - level.getGameTime()) / CHANNEL_TICKS;
        for (int i = 0; i < 4; i++) {
            double angle = level.random.nextDouble() * Mth.TWO_PI;
            batch.add(DarkSlayer.CYAN_DUST, player.getX() + Math.cos(angle) * radius,
                    player.getY() + level.random.nextDouble() * 2.0, player.getZ() + Math.sin(angle) * radius,
                    1, 0.05, 0.05, 0.05, 0.0);
        }
        batch.send();
        if (level.getGameTime() >= end) {
            stopChannel(player);
            absorb(player);
        }
    }

    // ===== A forma =====

    private static void absorb(ServerPlayer player) {
        int beasts = Math.min(Spectres.dismissAll(player), MonarcaRegistry.MAX_ABSORBED);
        if (beasts == 0) {
            refuse(player, "Nenhuma besta restou para absorver");
            return;
        }
        MistBar.set(player, 0.0);
        ServerLevel level = player.serverLevel();
        Form form = new Form(beasts, level.getGameTime());
        FORMS.put(player.getUUID(), form);
        showArmor(player, form);
        applyBuffs(player, form);
        Mimicry.draw(player);

        double y = player.getY() + player.getBbHeight() * 0.5;
        ParticleBatch batch = new ParticleBatch(level);
        batch.add(ParticleTypes.SOUL_FIRE_FLAME, player.getX(), y, player.getZ(), 60, 0.4, 0.7, 0.4, 0.12);
        batch.add(ParticleTypes.SOUL, player.getX(), y, player.getZ(), 30, 0.5, 0.8, 0.5, 0.06);
        for (int i = 0; i < 32; i++) {
            double angle = i * Mth.TWO_PI / 32;
            batch.add(ParticleTypes.SOUL_FIRE_FLAME, player.getX(), player.getY() + 0.15, player.getZ(), 0,
                    Math.cos(angle), 0.05, Math.sin(angle), 0.35);
        }
        batch.send();
        DarkSlayer.sound(level, player.position(), SoundEvents.WARDEN_ROAR, 1.6f, 1.5f);
        DarkSlayer.sound(level, player.position(), SoundEvents.ARMOR_EQUIP_NETHERITE.value(), 1.5f, 0.6f);
        DarkSlayer.sound(level, player.position(), SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, 1.5f, 0.6f);
        player.displayClientMessage(Component.literal(NAME + ": " + (beasts == 1 ? "1 besta absorvida"
                : beasts + " bestas absorvidas")).withStyle(ChatFormatting.AQUA), true);
    }

    // 1 ou 2 bestas: nível I; 3 ou 4: II; 5 ou 6: III
    private static int amplifier(Form form) {
        return (form.absorbed - 1) / 2;
    }

    private static void showArmor(ServerPlayer player, Form form) {
        Modifiers.set(player, MonarcaRegistry.SPECTRAL_ARMOR, ARMOR_ID, form.absorbed, AttributeModifier.Operation.ADD_VALUE);
    }

    // Curtos e renovados: somem sozinhos se o jogo fechar
    private static void applyBuffs(ServerPlayer player, Form form) {
        for (Holder<MobEffect> buff : List.of(MobEffects.DAMAGE_BOOST, MobEffects.DAMAGE_RESISTANCE)) {
            player.addEffect(new MobEffectInstance(buff, BUFF_TICKS, amplifier(form), false, false, true));
        }
    }

    private static void tickForm(ServerPlayer player, Form form) {
        if (!canAct(player) || !MistBar.isEvolved(player)) {
            end(player);
            return;
        }
        long now = player.level().getGameTime();
        if (Mimicry.isUpgrading(player)) {
            form.lastDamage++;
        }
        long left = form.lastDamage + IDLE_TICKS - now;
        if (left <= 0L) {
            collapse(player);
            return;
        }
        // A cada tick: só manda algo quando muda (voltar do End troca o corpo e perde os modificadores)
        showArmor(player, form);
        if (player.tickCount % REFRESH_TICKS == 0) {
            applyBuffs(player, form);
        }
        if (left <= WARNING_TICKS && left % 20 == 0) {
            player.playNotifySound(SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.5f, 1.4f);
        }
    }

    // A forma acaba sem castigo: a armadura, a Mimicry e os efeitos somem
    private static void end(ServerPlayer player) {
        Form form = FORMS.remove(player.getUUID());
        if (form == null) {
            return;
        }
        Modifiers.remove(player, MonarcaRegistry.SPECTRAL_ARMOR, ARMOR_ID);
        Mimicry.store(player, false);
        // Só os dela (mesmo nível e curtos): uma poção mais forte ou mais longa fica
        for (Holder<MobEffect> buff : List.of(MobEffects.DAMAGE_BOOST, MobEffects.DAMAGE_RESISTANCE)) {
            MobEffectInstance current = player.getEffect(buff);
            if (current != null && current.getAmplifier() == amplifier(form) && current.getDuration() <= BUFF_TICKS) {
                player.removeEffect(buff);
            }
        }
    }

    // Tempo demais sem ferir ninguém: a armadura se desfaz e leva as forças dele junto
    private static void collapse(ServerPlayer player) {
        end(player);
        ServerLevel level = player.serverLevel();
        player.setData(MonarcaRegistry.MIST_WEAK_END, level.getGameTime() + WEAK_TICKS);
        weaken(player);
        double y = player.getY() + player.getBbHeight() * 0.5;
        ParticleBatch batch = new ParticleBatch(level);
        batch.add(ParticleTypes.SOUL, player.getX(), y, player.getZ(), 40, 0.4, 0.7, 0.4, 0.08);
        batch.add(ParticleTypes.LARGE_SMOKE, player.getX(), y, player.getZ(), 25, 0.4, 0.7, 0.4, 0.02);
        batch.send();
        DarkSlayer.sound(level, player.position(), SoundEvents.ITEM_BREAK, 1.2f, 0.5f);
        DarkSlayer.sound(level, player.position(), SoundEvents.GLASS_BREAK, 1.0f, 0.5f);
        DarkSlayer.sound(level, player.position(), SoundEvents.SOUL_ESCAPE.value(), 2.0f, 0.6f);
        player.displayClientMessage(Component.literal("A névoa se desfaz, e a sua força vai com ela")
                .withStyle(ChatFormatting.DARK_GRAY), true);
    }

    // Os debuffs acompanham o que falta da fraqueza: leite e cura não tiram o castigo
    private static void weaken(ServerPlayer player) {
        int left = (int) weakLeft(player);
        for (Holder<MobEffect> debuff : List.of(MobEffects.WEAKNESS, MobEffects.MOVEMENT_SLOWDOWN)) {
            MobEffectInstance current = player.getEffect(debuff);
            if (left > 0 && (current == null || current.getAmplifier() < WEAK_AMPLIFIER)) {
                player.addEffect(new MobEffectInstance(debuff, left, WEAK_AMPLIFIER));
            }
        }
    }

    // ===== A cada tick =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Long channelEnd = CHANNELS.get(player.getUUID());
        if (channelEnd != null) {
            tickChannel(player, channelEnd);
        }
        Form form = FORMS.get(player.getUUID());
        if (form != null) {
            tickForm(player, form);
        } else if (player.tickCount % REFRESH_TICKS == 0 && player.isAlive() && weakLeft(player) > 0L
                && MistBar.isEvolved(player)) {
            weaken(player);
        }
    }

    // A canalização e o tempo que falta sem causar dano; depois, a fraqueza
    public static void syncClock(ServerPlayer player) {
        long activeEnd = 0L;
        int activeTicks = 0;
        Long channelEnd = CHANNELS.get(player.getUUID());
        Form form = FORMS.get(player.getUUID());
        if (channelEnd != null) {
            activeEnd = channelEnd;
            activeTicks = CHANNEL_TICKS;
        } else if (form != null) {
            activeEnd = form.lastDamage + IDLE_TICKS;
            activeTicks = IDLE_TICKS;
        }
        long weak = weakLeft(player);
        SkillClocks.sync(player, SkillClock.SPECTRAL_MIST, MistBar.isEvolved(player), activeEnd, activeTicks,
                weak > 0L ? player.level().getGameTime() + weak : 0L, WEAK_TICKS, 0L, 0);
    }

    // ===== Morte e saída =====

    // Antes dos drops: a Mimicry devolve o item do lugar dela
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            stopChannel(player);
            end(player);
        }
    }

    // Fugir na forma não evita o castigo: ele espera na volta
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            stopChannel(player);
            if (FORMS.containsKey(player.getUUID())) {
                collapse(player);
            }
        }
    }

    // O servidor fechar não é culpa dele
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            stopChannel(player);
            end(player);
        }
    }
}
