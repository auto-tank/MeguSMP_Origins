package com.drigohhh.megusmporigins.oraculo;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.oraculo.OraculoRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Shin (skill 1 do Oráculo do Indicador; o poder do NeoOrigins só roda /megusmp_origins_shin): a barra dourada, de 0 a 100%, em
// cima da fileira de fome (ShinClient).
// - Enche com os golpes dados e recebidos (corpo a corpo ou projétil) de jogadores e mobs, menos aliados (FTB Teams,
//   MediadorAllies): 2% por coração de dano e, desligado, mais 4% por golpe carregado (blowBonus). O dano conta depois da
//   armadura: sem esse valor fixo, contra alguém bem protegido a barra quase não andava. Ligado ele não vale, senão uma
//   arma rápida sustentaria o Shin para sempre.
// - Desligado, cai 1% por segundo; cada golpe pausa essa queda por 5s.
// - Com pelo menos 50%, a tecla liga o Shin (não dá para desligar): a aura dourada (desenhada pelo ShinClient) e a barra
//   sendo consumida cada vez mais rápido (cheia dura ~30s; ligado na metade, ~18s). Os golpes continuam enchendo, mas
//   não pausam o consumo. Três níveis, pelo dano dado e recebido desde que ligou: Força e Resistência I; as duas II com 5
//   corações; e, com 12, também Velocidade I.
// - A barra zerando com ele ligado: Fraqueza I e Mining Fatigue I por 30s e 1 minuto de cansaço em que a barra não
//   enche. O relógio do Shin acima da fome mostra o cansaço (SkillClock.SHIN).
// - Morrer zera a barra e desliga o Shin, sem o cansaço (o que já havia de cansaço continua).
// O estado e a barra ficam no valor base de atributos sincronizados (ver OraculoRegistry): o cliente desenha a barra e a
// aura com eles e sair do jogo não desliga o Shin.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Shin {
    public static final double MAX = 100.0;
    public static final double ACTIVATE_MIN = 50.0;
    public static final int NORMAL = 0;
    public static final int ACTIVE = 1;
    public static final int TIRED = 2;

    // 2% por coração = 1% por ponto de vida
    private static final double GAIN_PER_DAMAGE = 1.0;
    // Só desligado: 4% a mais por golpe dado ou recebido
    private static final double GAIN_PER_BLOW = 4.0;
    // A partir desta carga do ataque um golpe de jogador conta como carregado (a mesma do crítico vanilla)
    private static final float CHARGED = 0.9f;
    // Desligado: 1% por segundo, pausado por 5s depois de cada golpe
    private static final int PAUSE_TICKS = 5 * 20;
    private static final int IDLE_STEP_TICKS = 20;
    // Ligado: o consumo começa em START_RATE% por segundo e sobe RAMP% por segundo a cada segundo. Com esses dois, de
    // 100% sem golpes ele dura 30s, e de 50%, 18s
    private static final double START_RATE = 35.0 / 18.0;
    private static final double RAMP = 1.0 / 10.8;
    // A barra cai em passos de 1% (para não mandar o atributo ao cliente todo tick)
    private static final double DRAIN_STEP = 1.0;

    // Os níveis: dano dado e recebido (em pontos de vida) desde que ligou para o II e o III
    private static final double TIER_2_DAMAGE = 5 * 2.0;
    private static final double TIER_3_DAMAGE = 12 * 2.0;
    // Renovados a cada segundo: acabam logo depois que o Shin acaba
    private static final int BUFF_TICKS = 40;
    private static final int BUFF_REFRESH_TICKS = 20;

    // O cansaço: Fraqueza I e Mining Fatigue I por 30s, e 1 minuto sem encher a barra
    private static final int FATIGUE_TICKS = 30 * 20;
    private static final int TIRED_TICKS = 60 * 20;

    private static final DustParticleOptions GOLD_DUST = new DustParticleOptions(new Vector3f(1.0f, 0.78f, 0.2f), 1.4f);

    // Só no servidor: o que falta de consumo para o próximo passo de 1% com o Shin ligado
    private static final Map<UUID, Double> DRAIN_DEBT = new HashMap<>();

    private Shin() {}

    // ===== Leitura (vale nos dois lados: os atributos são sincronizados) =====

    public static boolean isOraculo(Player player) {
        return player.getAttributeValue(OraculoRegistry.ORACULO) > 0;
    }

    public static double shin(Player player) {
        return player.getAttributeBaseValue(OraculoRegistry.SHIN);
    }

    public static int state(Player player) {
        return (int) Math.round(player.getAttributeBaseValue(OraculoRegistry.SHIN_STATE));
    }

    public static boolean isActive(Player player) {
        return isOraculo(player) && state(player) == ACTIVE;
    }

    // ===== A tecla =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_shin")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void use(ServerPlayer player) {
        if (!isOraculo(player) || !SkillClocks.freshPress(player, SkillClock.SHIN) || player.isSpectator()
                || player.isDeadOrDying() || state(player) == ACTIVE) {
            return;
        }
        if (state(player) == TIRED) {
            SkillClocks.refuseIfCooling(player, player.getData(OraculoRegistry.SHIN_TIRED_END), 0, "Shin");
            return;
        }
        if (shin(player) < ACTIVATE_MIN) {
            player.displayClientMessage(Component.literal("O Shin precisa de " + (int) ACTIVATE_MIN + "% da barra")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        activate(player);
    }

    private static void activate(ServerPlayer player) {
        setState(player, ACTIVE);
        player.setData(OraculoRegistry.SHIN_ACTIVE_TICKS, 0);
        player.setData(OraculoRegistry.SHIN_DAMAGE_TRADED, 0.0);
        DRAIN_DEBT.remove(player.getUUID());
        applyBuffs(player, 1);
        announce(player, SoundEvents.BEACON_POWER_SELECT, 1.4f);
        ((ServerLevel) player.level()).sendParticles(GOLD_DUST, player.getX(), player.getY() + 1.0, player.getZ(),
                40, 0.5, 0.8, 0.5, 0.0);
    }

    // A barra zerou com ele ligado: o cansaço
    private static void exhaust(ServerPlayer player) {
        long now = player.level().getGameTime();
        setShin(player, 0.0);
        setState(player, TIRED);
        player.setData(OraculoRegistry.SHIN_TIRED_END, now + TIRED_TICKS);
        endActive(player);
        player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, FATIGUE_TICKS, 0));
        player.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, FATIGUE_TICKS, 0));
        announce(player, SoundEvents.BEACON_DEACTIVATE, 0.8f);
    }

    // Só no servidor: tira o que o Shin ligado deixa no jogador (sem mexer na barra nem no estado)
    private static void endActive(ServerPlayer player) {
        DRAIN_DEBT.remove(player.getUUID());
        player.setData(OraculoRegistry.SHIN_ACTIVE_TICKS, 0);
        player.setData(OraculoRegistry.SHIN_DAMAGE_TRADED, 0.0);
        removeBuff(player, MobEffects.DAMAGE_BOOST);
        removeBuff(player, MobEffects.DAMAGE_RESISTANCE);
        removeBuff(player, MobEffects.MOVEMENT_SPEED);
    }

    // Todos por perto ouvem
    private static void announce(ServerPlayer player, SoundEvent sound, float pitch) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, 1.0f, pitch);
    }

    // ===== Os buffs =====

    private static int tier(double damageTraded) {
        return damageTraded >= TIER_3_DAMAGE ? 3 : damageTraded >= TIER_2_DAMAGE ? 2 : 1;
    }

    // Ambientes (como os do sinalizador), sem partículas (a aura já está lá) e com o ícone
    private static void applyBuffs(ServerPlayer player, int tier) {
        int amplifier = Math.min(tier, 2) - 1;
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, BUFF_TICKS, amplifier, true, false, true));
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, BUFF_TICKS, amplifier, true, false, true));
        if (tier >= 3) {
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, BUFF_TICKS, 0, true, false, true));
        }
    }

    // Só tira o que parece ser do Shin (ambiente e curto), e não uma poção ou um sinalizador
    private static void removeBuff(ServerPlayer player, Holder<MobEffect> effect) {
        MobEffectInstance instance = player.getEffect(effect);
        if (instance != null && instance.isAmbient() && !instance.isInfiniteDuration()
                && instance.getDuration() <= BUFF_TICKS && instance.getAmplifier() <= 2) {
            player.removeEffect(effect);
        }
    }

    // ===== Os golpes =====

    // O dano que entrou, contando o que os corações dourados seguraram (getNewDamage já vem sem eles)
    static float landed(LivingDamageEvent.Post event) {
        return event.getNewDamage() + event.getReduction(DamageContainer.Reduction.ABSORPTION);
    }

    // O ataque dele está carregado (durante o próprio golpe: a carga só zera no fim dele)
    static boolean isCharged(Player attacker) {
        return attacker.getAttackStrengthScale(0.5f) > CHARGED;
    }

    // O golpe dá os 4% fixos: corpo a corpo (carregado, se for de um jogador) ou projétil. Espinhos, fogo e afins não
    private static double blowBonus(DamageSource source) {
        if (source.is(DamageTypeTags.IS_PROJECTILE)) {
            return GAIN_PER_BLOW;
        }
        if (!source.isDirect() || source.is(DamageTypes.THORNS)) {
            return 0.0;
        }
        return source.getEntity() instanceof Player attacker && !isCharged(attacker) ? 0.0 : GAIN_PER_BLOW;
    }

    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        LivingEntity victim = event.getEntity();
        float damage = landed(event);
        if (victim.level().isClientSide || damage <= 0) {
            return;
        }
        Entity attacker = event.getSource().getEntity();
        if (victim instanceof ServerPlayer player && isOraculo(player) && attacker instanceof LivingEntity hitter
                && counts(player, hitter)) {
            hit(player, damage, event.getSource());
        }
        if (attacker instanceof ServerPlayer player && isOraculo(player) && counts(player, victim)) {
            hit(player, damage, event.getSource());
        }
    }

    // Jogadores e mobs, menos ele mesmo e os aliados
    private static boolean counts(ServerPlayer player, LivingEntity other) {
        return other != player && (other instanceof Mob || other instanceof Player) && !MediadorAllies.isAlly(player, other);
    }

    private static void hit(ServerPlayer player, double damage, DamageSource source) {
        int state = state(player);
        if (state == TIRED) {
            return;
        }
        double gain = damage * GAIN_PER_DAMAGE;
        if (state == ACTIVE) {
            double before = player.getData(OraculoRegistry.SHIN_DAMAGE_TRADED);
            double after = before + damage;
            player.setData(OraculoRegistry.SHIN_DAMAGE_TRADED, after);
            if (tier(after) > tier(before)) {
                applyBuffs(player, tier(after));
                announce(player, SoundEvents.BEACON_POWER_SELECT, 1.0f + 0.3f * tier(after));
            }
        } else {
            long now = player.level().getGameTime();
            // Uma vez por tick: os outros alvos da varredura são o mesmo golpe
            if (player.getData(OraculoRegistry.SHIN_LAST_HIT) != now) {
                gain += blowBonus(source);
            }
            player.setData(OraculoRegistry.SHIN_LAST_HIT, now);
        }
        setShin(player, shin(player) + gain);
    }

    // ===== O tick =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean oraculo = isOraculo(player);
        if (!oraculo) {
            // Trocou de origem: nada fica para trás
            if (state(player) == ACTIVE) {
                endActive(player);
            }
            if (shin(player) > 0 || state(player) != NORMAL) {
                setShin(player, 0.0);
                setState(player, NORMAL);
            }
        } else {
            // O relógio do mundo pode ter voltado: o fim do cansaço e o último golpe nunca ficam no futuro
            SkillClocks.clampStoredTime(player, OraculoRegistry.SHIN_TIRED_END, TIRED_TICKS);
            SkillClocks.clampStoredTime(player, OraculoRegistry.SHIN_LAST_HIT, 0);
            long now = player.level().getGameTime();
            switch (state(player)) {
                case ACTIVE -> activeTick(player);
                case TIRED -> {
                    if (now >= player.getData(OraculoRegistry.SHIN_TIRED_END)) {
                        setState(player, NORMAL);
                    }
                }
                default -> {
                    if (shin(player) > 0 && now - player.getData(OraculoRegistry.SHIN_LAST_HIT) >= PAUSE_TICKS
                            && now % IDLE_STEP_TICKS == 0) {
                        setShin(player, shin(player) - DRAIN_STEP);
                    }
                }
            }
        }
        long tiredEnd = player.getData(OraculoRegistry.SHIN_TIRED_END);
        long tiredStart = tiredEnd - TIRED_TICKS;
        SkillClocks.sync(player, SkillClock.SHIN, oraculo, 0L, 0, tiredStart + FATIGUE_TICKS, FATIGUE_TICKS,
                tiredEnd, TIRED_TICKS - FATIGUE_TICKS);
    }

    private static void activeTick(ServerPlayer player) {
        int ticks = player.getData(OraculoRegistry.SHIN_ACTIVE_TICKS) + 1;
        player.setData(OraculoRegistry.SHIN_ACTIVE_TICKS, ticks);
        double rate = START_RATE + RAMP * ticks / 20.0;
        double debt = DRAIN_DEBT.getOrDefault(player.getUUID(), 0.0) + rate / 20.0;
        int steps = (int) (debt / DRAIN_STEP);
        DRAIN_DEBT.put(player.getUUID(), debt - steps * DRAIN_STEP);
        if (steps > 0) {
            setShin(player, shin(player) - steps * DRAIN_STEP);
        }
        if (shin(player) <= 0) {
            exhaust(player);
            return;
        }
        if (ticks % BUFF_REFRESH_TICKS == 0) {
            applyBuffs(player, tier(player.getData(OraculoRegistry.SHIN_DAMAGE_TRADED)));
        }
    }

    private static void setShin(ServerPlayer player, double value) {
        AttributeInstance instance = player.getAttribute(OraculoRegistry.SHIN);
        if (instance != null) {
            instance.setBaseValue(Math.clamp(value, 0.0, MAX));
        }
    }

    private static void setState(ServerPlayer player, int state) {
        AttributeInstance instance = player.getAttribute(OraculoRegistry.SHIN_STATE);
        if (instance != null) {
            instance.setBaseValue(state);
        }
    }

    // ===== Morte e saída =====

    // O valor base dos atributos passa para o jogador que renasce: a barra zera e o Shin desliga, sem o cansaço (o que
    // já havia de cansaço continua: o fim dele é mantido ao morrer)
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (event.isWasDeath() && event.getEntity() instanceof ServerPlayer player) {
            DRAIN_DEBT.remove(player.getUUID());
            setShin(player, 0.0);
            setState(player, player.getData(OraculoRegistry.SHIN_TIRED_END) > player.level().getGameTime() ? TIRED : NORMAL);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        DRAIN_DEBT.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        DRAIN_DEBT.clear();
    }
}
