package com.drigohhh.megusmporigins.pinoquio;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.registry.efeitos.EfeitosRegistry;
import com.drigohhh.megusmporigins.registry.pinoquio.PinoquioRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

// Dar Corda (1ª habilidade, /megusmp_origins_wind_up) e Soltar a Corda (2ª, /megusmp_origins_wind_up_release): os poderes do NeoOrigins
// só rodam os comandos; daqui para frente é o MeguSMP Origins.
// - Dar Corda só puxa a corda, até 5 voltas, e cada volta é uma aposta: a 1ª sempre pega, a 2ª tem 75% e da 3ª em diante
//   75% − 2,3^n (3ª 62,8%, 4ª 47%, 5ª 10,6%). As voltas ficam guardadas até ele soltar a corda.
// - Soltar a Corda transforma as n voltas em Força, Resistência e Velocidade de nível n por 1 minuto, com o motor do
//   coração zumbindo em loop enquanto durarem (WindUpClient). Com a corda solta, qualquer um dos dois botões dá mais uma
//   volta: se pegar, o nível sobe e o minuto renova. Quando o minuto acaba, a corda desenrola e tudo recomeça.
// - Se uma volta falha (de qualquer um dos dois jeitos), a corda trava: as voltas e os buffs somem, a habilidade entra em
//   recarga de 60s e as peças de metal superaquecem. O superaquecimento não é fogo vanilla: por 10s ele perde 1 de vida
//   por segundo (tipo de dano megusmp_origins:overheat, que ignora armadura e Resistência ao Fogo) e solta fumaça e brasas; água,
//   chuva ou a Oxidação esfriam o metal e o encerram na hora, num chiado de vapor. Cada golpe corpo a corpo (soco ou arma) que
//   acerta nesse tempo põe fogo no alvo e dá Corta-Cura por 3s.
// - O coração (e o corpo petrificado) não dá corda.
// No Evoluído (PainBar.isEvolved):
// - cada volta gasta Dor (10%, 10%, 15%, 20% e 30%); sem Dor bastante, a volta sai de graça;
// - cada falha soma 10% de chance nas próximas voltas, até uma pegar;
// - numa falha ele superaquece igual, mas ganha os buffs do nível daquela volta por 10s e depois fica só com uma volta a
//   menos: as voltas que tinha continuam como estavam (guardadas, ou a corda solta com o resto do minuto, que o vanilla
//   devolve quando os 10s acabam). A recarga é de 20s.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class WindUp {
    // Tipo de dano próprio (data/megusmp_origins/damage_type): ignora armadura e, por não ser fogo, a Resistência ao Fogo; não
    // empurra (tag no_knockback, como o fogo vanilla)
    public static final ResourceKey<DamageType> OVERHEAT =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "overheat"));

    private static final int MAX_TURNS = 5;
    private static final int BUFF_TICKS = 60 * 20;
    private static final int COOLDOWN_TICKS = 60 * 20;
    private static final int OVERHEAT_TICKS = 10 * 20;
    // Mesmo ritmo do fogo vanilla: 1 de vida por segundo
    private static final float OVERHEAT_DAMAGE = 1.0f;
    // Fogo nos alvos igual ao do Aspecto Flamejante I
    private static final int TARGET_FIRE_TICKS = 4 * 20;
    private static final int HEAL_CUT_TICKS = 3 * 20;
    // Chances em %: a da 2ª volta é fixa e da 3ª em diante cai 2,3^n
    private static final double BASE_CHANCE = 75.0;
    private static final double DECAY_BASE = 2.3;
    // Evoluído: a Dor de cada volta, a chance a mais por falha, os buffs da volta que falhou e a recarga
    private static final double[] PAIN_COST = {10.0, 10.0, 15.0, 20.0, 30.0};
    private static final double PITY_PER_FAIL = 10.0;
    private static final int FAILED_TURN_BUFF_TICKS = 10 * 20;
    private static final int EVOLVED_COOLDOWN_TICKS = 20 * 20;

    private static final ResourceLocation MOTOR_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "wind_up_turns");
    private static final List<Holder<MobEffect>> BUFFS =
            List.of(MobEffects.DAMAGE_BOOST, MobEffects.DAMAGE_RESISTANCE, MobEffects.MOVEMENT_SPEED);
    private static final DecimalFormat PERCENT =
            new DecimalFormat("0.#", DecimalFormatSymbols.getInstance(Locale.forLanguageTag("pt-BR")));

    // Voltas dadas e, com a corda solta, o gameTime em que o minuto de buffs acaba (só no servidor)
    private static final class Spring {
        int turns;
        boolean released;
        long expiresAt;
    }

    private static final Map<UUID, Spring> WOUND = new HashMap<>();
    // gameTime em que o superaquecimento e a recarga de cada jogador terminam (só no servidor)
    private static final Map<UUID, Long> OVERHEAT_ENDS = new HashMap<>();
    private static final Map<UUID, Long> COOLDOWN_ENDS = new HashMap<>();
    // Evoluído: falhas seguidas desde a última volta que pegou (cada uma soma 10% de chance)
    private static final Map<UUID, Integer> FAILS = new HashMap<>();
    // Contagem de apertos de tecla de habilidade (SkillKeyPayload) no último uso: segurar a tecla gera repetições do
    // teclado que o NeoOrigins também entende como ativação, e sem isso uma tecla segura daria várias voltas seguidas
    private static final Map<UUID, Integer> LAST_PRESS = new HashMap<>();

    private WindUp() {}

    // Vale nos dois lados: a corda está solta (com o motor zumbindo)
    public static boolean isWound(Player player) {
        return player.getAttributeValue(PinoquioRegistry.WIND_UP) > 0;
    }

    // Chamados pelos poderes no NeoOrigins (que rodam comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_wind_up")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    if (canUse(player)) {
                        pull(player);
                    }
                    return 1;
                }));
        event.getDispatcher().register(Commands.literal("megusmp_origins_wind_up_release")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    if (canUse(player)) {
                        release(player);
                    }
                    return 1;
                }));
    }

    // O coração e o corpo petrificado não dão corda; nem durante a recarga, nem com a tecla segura
    private static boolean canUse(ServerPlayer player) {
        if (ClockworkBody.state(player) != ClockworkBody.NORMAL) {
            if (ClockworkBody.isHeartForm(player)) {
                player.displayClientMessage(Component.literal("O coração não consegue dar corda"), true);
            }
            return false;
        }
        long remaining = remainingCooldown(player);
        if (remaining > 0) {
            player.displayClientMessage(Component.literal("Dar Corda em recarga (" + (remaining + 19) / 20 + "s)"), true);
            return false;
        }
        int presses = SkillKeyPayload.presses(player);
        Integer last = LAST_PRESS.put(player.getUUID(), presses);
        return last == null || presses > last;
    }

    // Uma volta na corda: guardada até soltar, ou, com a corda já solta, sobe o nível e renova o minuto
    private static void pull(ServerPlayer player) {
        Spring spring = WOUND.computeIfAbsent(player.getUUID(), id -> new Spring());
        int turn = spring.turns + 1;
        if (turn > MAX_TURNS) {
            player.displayClientMessage(Component.literal("A corda já está no limite (" + MAX_TURNS + " voltas)")
                    .withStyle(ChatFormatting.GOLD), true);
            return;
        }
        playSound(player, PinoquioRegistry.WIND_UP_PULL.get(), 1.0f);
        boolean evolved = PainBar.isEvolved(player);
        if (evolved && PainBar.pain(player) >= PAIN_COST[turn - 1]) {
            PainBar.add(player, -PAIN_COST[turn - 1]);
        }
        if (player.getRandom().nextDouble() * 100 >= chance(player, turn)) {
            if (evolved) {
                failTurn(player, spring, turn);
            } else {
                jam(player);
            }
            return;
        }
        FAILS.remove(player.getUUID());
        spring.turns = turn;
        String next = turn < MAX_TURNS ? "Próxima: " + PERCENT.format(chance(player, turn + 1)) + "%" : "Corda no limite";
        if (spring.released) {
            applyBuffs(player, spring);
            player.displayClientMessage(Component.literal(turn + "ª volta: nível " + turn + " por mais 1 minuto! " + next)
                    .withStyle(ChatFormatting.GOLD), true);
        } else {
            player.displayClientMessage(Component.literal(turn + "ª volta na corda! " + next + " (solte com a 2ª habilidade)")
                    .withStyle(ChatFormatting.GOLD), true);
        }
    }

    // Solta a corda: as voltas guardadas viram os buffs. Com ela já solta, o botão também dá mais uma volta.
    private static void release(ServerPlayer player) {
        Spring spring = WOUND.get(player.getUUID());
        if (spring != null && spring.released) {
            pull(player);
            return;
        }
        if (spring == null || spring.turns == 0) {
            player.displayClientMessage(Component.literal("Dê corda antes de soltar"), true);
            return;
        }
        spring.released = true;
        applyBuffs(player, spring);
        player.displayClientMessage(Component.literal("Corda solta! Força, Resistência e Velocidade nível " + spring.turns
                + " por 1 minuto").withStyle(ChatFormatting.GOLD), true);
    }

    // A chance com os 10% a mais por falha do Evoluído
    private static double chance(ServerPlayer player, int turn) {
        return Math.min(100.0, chance(turn) + PITY_PER_FAIL * FAILS.getOrDefault(player.getUUID(), 0));
    }

    // Chance (em %) de a volta pegar: a 1ª sempre, a 2ª 75% e da 3ª em diante 75% − 2,3^n, nunca abaixo de 0
    private static double chance(int turn) {
        if (turn <= 1) {
            return 100.0;
        }
        if (turn == 2) {
            return BASE_CHANCE;
        }
        return Math.max(0.0, BASE_CHANCE - Math.pow(DECAY_BASE, turn));
    }

    // Força, Resistência e Velocidade de nível igual ao número de voltas, por 1 minuto (renovado a cada volta nova)
    private static void applyBuffs(ServerPlayer player, Spring spring) {
        spring.expiresAt = player.level().getGameTime() + BUFF_TICKS;
        for (Holder<MobEffect> buff : BUFFS) {
            player.addEffect(new MobEffectInstance(buff, BUFF_TICKS, spring.turns - 1));
        }
        setMotor(player, spring.turns);
        // O mesmo estouro de fogo de artifício do coração criando pernas, sem ferir ninguém, e o som do buff no mesmo
        // volume do dele
        ClockworkBody.fireworkBurst(player.serverLevel(), player.position(), true);
        playSound(player, PinoquioRegistry.WIND_UP_BUFF.get(), ClockworkBody.BURST_VOLUME);
        player.serverLevel().sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX(),
                player.getY() + player.getBbHeight() * 0.6, player.getZ(), 6 + 4 * spring.turns, 0.3, 0.4, 0.3, 0.15);
    }

    // O minuto da corda solta acabou (ou os buffs sumiram antes, por leite ou totem): a corda desenrola e o motor para
    @SubscribeEvent
    public static void onWoundTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Spring spring = WOUND.get(player.getUUID());
        if (spring == null || !spring.released) {
            return;
        }
        if (player.level().getGameTime() >= spring.expiresAt || !player.hasEffect(MobEffects.DAMAGE_BOOST)) {
            WOUND.remove(player.getUUID());
            setMotor(player, 0);
            player.displayClientMessage(Component.literal("A corda desenrolou").withStyle(ChatFormatting.GRAY), true);
        }
    }

    // A corda travou: as voltas e os buffs somem, a recarga começa e as peças de metal superaquecem
    private static void jam(ServerPlayer player) {
        Spring spring = WOUND.remove(player.getUUID());
        if (spring != null && spring.released) {
            removeBuffs(player, spring.turns);
        }
        setMotor(player, 0);
        overheat(player, COOLDOWN_TICKS);
        player.displayClientMessage(Component.literal("A corda travou! Seu coração superaqueceu")
                .withStyle(ChatFormatting.RED), true);
    }

    // Evoluído: a volta falhou, mas os buffs do nível dela valem por 10s; depois ele fica com as voltas que já tinha
    // (uma a menos que a tentada). Se a corda estava solta, o vanilla guarda os buffs do nível anterior por baixo e os
    // devolve, com o resto do minuto, quando os 10s acabam
    private static void failTurn(ServerPlayer player, Spring spring, int turn) {
        FAILS.merge(player.getUUID(), 1, Integer::sum);
        for (Holder<MobEffect> buff : BUFFS) {
            player.addEffect(new MobEffectInstance(buff, FAILED_TURN_BUFF_TICKS, turn - 1));
        }
        if (spring.turns == 0 && !spring.released) {
            WOUND.remove(player.getUUID());
        }
        overheat(player, EVOLVED_COOLDOWN_TICKS);
        player.displayClientMessage(Component.literal("A corda travou! Nível " + turn + " por 10s")
                .withStyle(ChatFormatting.RED), true);
    }

    // A recarga começa e as peças de metal superaquecem
    private static void overheat(ServerPlayer player, int cooldownTicks) {
        long now = player.level().getGameTime();
        COOLDOWN_ENDS.put(player.getUUID(), now + cooldownTicks);
        OVERHEAT_ENDS.put(player.getUUID(), now + OVERHEAT_TICKS);
        // O primeiro dano já sai na hora, como no fogo vanilla; os outros vêm a cada segundo em onPlayerTick
        player.hurt(player.damageSources().source(OVERHEAT), OVERHEAT_DAMAGE);

        playSound(player, PinoquioRegistry.WIND_UP_JAM.get(), 1.0f);
        ServerLevel level = player.serverLevel();
        double y = player.getY() + player.getBbHeight() * 0.6;
        level.sendParticles(ParticleTypes.LAVA, player.getX(), y, player.getZ(), 8, 0.2, 0.2, 0.2, 0.0);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, player.getX(), y, player.getZ(), 12, 0.3, 0.4, 0.3, 0.02);
        level.sendParticles(ParticleTypes.FLAME, player.getX(), y, player.getZ(), 20, 0.3, 0.4, 0.3, 0.05);
    }

    // O corpo parou (Posso me mexer! Posso falar!): a corda desenrola na hora, sem recarga nem superaquecimento
    public static void unwind(ServerPlayer player) {
        Spring spring = WOUND.remove(player.getUUID());
        if (spring != null && spring.released) {
            removeBuffs(player, spring.turns);
        }
        setMotor(player, 0);
    }

    // Só tira os efeitos que são da corda (mesmo nível): uma poção mais forte do mesmo efeito fica
    private static void removeBuffs(ServerPlayer player, int turns) {
        for (Holder<MobEffect> buff : BUFFS) {
            MobEffectInstance current = player.getEffect(buff);
            if (current != null && current.getAmplifier() == turns - 1) {
                player.removeEffect(buff);
            }
        }
    }

    // Quantas voltas a corda solta tem, para os clientes tocarem o motor (0 = parado)
    private static void setMotor(ServerPlayer player, int turns) {
        AttributeInstance instance = player.getAttribute(PinoquioRegistry.WIND_UP);
        if (instance == null) {
            return;
        }
        if (turns <= 0) {
            instance.removeModifier(MOTOR_ID);
        } else {
            instance.addOrUpdateTransientModifier(new AttributeModifier(MOTOR_ID, turns, AttributeModifier.Operation.ADD_VALUE));
        }
    }

    // gameTime em que o superaquecimento atual acaba (0 = nenhum): cada superaquecimento é um só (PainBar)
    public static long overheatEnd(ServerPlayer player) {
        Long end = OVERHEAT_ENDS.get(player.getUUID());
        return end == null ? 0L : end;
    }

    private static boolean isOverheated(ServerPlayer player) {
        Long end = OVERHEAT_ENDS.get(player.getUUID());
        return end != null && player.level().getGameTime() < end;
    }

    // Durante o superaquecimento: dano a cada segundo, fumaça e brasas saindo do corpo
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Long end = OVERHEAT_ENDS.get(player.getUUID());
        if (end == null) {
            return;
        }
        long left = end - player.level().getGameTime();
        if (left <= 0 || !player.isAlive()) {
            OVERHEAT_ENDS.remove(player.getUUID());
            return;
        }
        ServerLevel level = player.serverLevel();
        double y = player.getY() + player.getBbHeight() * 0.6;
        // Água, chuva ou a Oxidação (Minha boneca de lata) esfriam o metal: o superaquecimento acaba na hora, sem mais
        // dano, num chiado de vapor
        if (player.isInWaterRainOrBubble() || player.hasEffect(PinoquioRegistry.OXIDATION)) {
            OVERHEAT_ENDS.remove(player.getUUID());
            level.sendParticles(ParticleTypes.CLOUD, player.getX(), y, player.getZ(), 12, 0.3, 0.4, 0.3, 0.03);
            level.sendParticles(ParticleTypes.WHITE_SMOKE, player.getX(), y, player.getZ(), 12, 0.3, 0.4, 0.3, 0.03);
            RandomSource random = player.getRandom();
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.LAVA_EXTINGUISH,
                    SoundSource.PLAYERS, 0.8f, 2.6f + (random.nextFloat() - random.nextFloat()) * 0.8f);
            player.displayClientMessage(Component.literal("Suas peças esfriaram").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (left % 20 == 0 && left < OVERHEAT_TICKS) {
            player.hurt(player.damageSources().source(OVERHEAT), OVERHEAT_DAMAGE);
        }
        if (left % 2 != 0) {
            return;
        }
        level.sendParticles(ParticleTypes.SMOKE, player.getX(), y, player.getZ(), 2, 0.25, 0.4, 0.25, 0.01);
        if (left % 6 == 0) {
            level.sendParticles(ParticleTypes.LAVA, player.getX(), y, player.getZ(), 1, 0.2, 0.3, 0.2, 0.0);
        }
    }

    // Golpe corpo a corpo (soco ou arma) do Pinóquio superaquecido que acertou: o alvo pega fogo e fica sem se
    // curar (os aliados levam só o golpe)
    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        DamageSource source = event.getSource();
        LivingEntity target = event.getEntity();
        if (!source.is(DamageTypes.PLAYER_ATTACK) || !(source.getEntity() instanceof ServerPlayer player)
                || !isOverheated(player) || MediadorAllies.isAlly(player, target)
                || (event.getNewDamage() <= 0 && event.getReduction(DamageContainer.Reduction.ABSORPTION) <= 0)) {
            return;
        }
        target.igniteForTicks(TARGET_FIRE_TICKS);
        target.addEffect(new MobEffectInstance(EfeitosRegistry.HEAL_CUT, HEAL_CUT_TICKS), player);
        player.serverLevel().sendParticles(ParticleTypes.FLAME, target.getX(), target.getY() + target.getBbHeight() * 0.5,
                target.getZ(), 10, 0.25, 0.3, 0.25, 0.02);
    }

    private static void playSound(ServerPlayer player, SoundEvent sound, float volume) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, volume, 1.0f);
    }

    private static long remainingCooldown(ServerPlayer player) {
        Long end = COOLDOWN_ENDS.get(player.getUUID());
        return end == null ? 0 : Math.max(0, end - player.level().getGameTime());
    }

    // Os relógios acima da fome, um por tecla:
    // - Dar Corda: numa falha, o superaquecimento em vermelho e o resto do minuto de recarga em cinza;
    // - Soltar a Corda: o minuto dos buffs em laranja (volta cheio quando uma volta o renova).
    @SubscribeEvent
    public static void onClockTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean pinocchio = ClockworkBody.isClockwork(player);
        long now = player.level().getGameTime();
        Long overheatEnd = OVERHEAT_ENDS.get(player.getUUID());
        int cooldownTicks = PainBar.isEvolved(player) ? EVOLVED_COOLDOWN_TICKS : COOLDOWN_TICKS;
        SkillClocks.sync(player, SkillClock.WIND_UP, pinocchio, 0L, 0,
                overheatEnd != null && overheatEnd > now ? overheatEnd : 0L, OVERHEAT_TICKS,
                now + remainingCooldown(player), cooldownTicks - OVERHEAT_TICKS);
        Spring spring = WOUND.get(player.getUUID());
        long buffEnd = spring != null && spring.released && spring.expiresAt > now ? spring.expiresAt : 0L;
        SkillClocks.sync(player, SkillClock.WIND_UP_RELEASE, pinocchio, buffEnd, BUFF_TICKS, 0L, 0, 0L, 0);
    }

    // O modificador do motor é temporário: com a corda ainda solta, ele volta no login
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Spring spring = WOUND.get(player.getUUID());
            if (spring != null && spring.released && player.level().getGameTime() < spring.expiresAt) {
                setMotor(player, spring.turns);
            }
        }
    }

    // Ao morrer a corda desenrola e o superaquecimento acaba (a recarga continua contando)
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (event.isWasDeath()) {
            WOUND.remove(event.getEntity().getUUID());
            OVERHEAT_ENDS.remove(event.getEntity().getUUID());
        }
    }

    // A contagem de apertos do SkillKeyPayload recomeça do zero no próximo login
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_PRESS.remove(event.getEntity().getUUID());
        FAILS.remove(event.getEntity().getUUID());
    }
}
