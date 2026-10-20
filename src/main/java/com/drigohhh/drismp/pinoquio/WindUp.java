package com.drigohhh.drismp.pinoquio;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.network.SkillKeyPayload;
import com.drigohhh.drismp.registry.efeitos.EfeitosRegistry;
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

// Dar Corda: o poder do NeoOrigins só roda /drismp_wind_up; daqui para frente é o DriSMP.
// Cada aperto é uma volta na corda ligada ao coração do Pinóquio, e cada volta é uma aposta: a 1ª sempre pega, a 2ª
// tem 75% e da 3ª em diante 75% − 2,3^n (3ª 62,8%, 4ª 47%, 5ª 10,6%; da 6ª em diante 0%, sempre trava).
// Com n voltas ele tem Força, Resistência e Velocidade de nível n por 1 minuto, e cada volta nova renova o minuto.
// Se o minuto acaba sem volta nova, a corda desenrola e a próxima volta é a 1ª de novo.
// Se a volta falha, a corda trava: os buffs somem, a skill entra em recarga de 60s e as peças de metal superaquecem.
// O superaquecimento não é fogo vanilla (nada o apaga, nem água nem chuva): por 10s ele perde 1 de vida por segundo
// (tipo de dano drismp:overheat, que ignora armadura e Resistência ao Fogo) e solta fumaça e brasas; molhado, o metal
// chia e solta vapor. Cada golpe corpo a corpo (soco ou arma) que acerta nesse tempo põe fogo no alvo e dá Corta-Cura
// por 3s.
@EventBusSubscriber(modid = DriSMP.MODID)
public final class WindUp {
    // Tipo de dano próprio (data/drismp/damage_type): ignora armadura e, por não ser fogo, a Resistência ao Fogo; não
    // empurra (tag no_knockback, como o fogo vanilla)
    public static final ResourceKey<DamageType> OVERHEAT =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "overheat"));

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

    private static final List<Holder<MobEffect>> BUFFS =
            List.of(MobEffects.DAMAGE_BOOST, MobEffects.DAMAGE_RESISTANCE, MobEffects.MOVEMENT_SPEED);
    private static final DecimalFormat PERCENT =
            new DecimalFormat("0.#", DecimalFormatSymbols.getInstance(Locale.forLanguageTag("pt-BR")));

    // Voltas dadas e o gameTime em que acaba o minuto de buffs da última volta (só no servidor)
    private record Spring(int turns, long expiresAt) {}

    private static final Map<UUID, Spring> WOUND = new HashMap<>();
    // gameTime em que o superaquecimento e a recarga de cada jogador terminam (só no servidor)
    private static final Map<UUID, Long> OVERHEAT_ENDS = new HashMap<>();
    private static final Map<UUID, Long> COOLDOWN_ENDS = new HashMap<>();
    // Contagem de apertos de tecla de habilidade (SkillKeyPayload) na última volta: segurar a tecla gera repetições do
    // teclado que o NeoOrigins também entende como ativação, e sem isso uma tecla segura daria várias voltas seguidas
    private static final Map<UUID, Integer> LAST_PRESS = new HashMap<>();

    private WindUp() {}

    // Chamado pelo poder no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("drismp_wind_up")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    turn(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void turn(ServerPlayer player) {
        long remaining = remainingCooldown(player);
        if (remaining > 0) {
            player.displayClientMessage(Component.literal("Dar Corda em recarga (" + (remaining + 19) / 20 + "s)"), true);
            return;
        }
        int presses = SkillKeyPayload.presses(player);
        Integer last = LAST_PRESS.put(player.getUUID(), presses);
        if (last != null && presses <= last) {
            return;
        }

        int turn = currentTurns(player) + 1;
        // A catraca da corda: o som da besta sendo carregada, mais agudo a cada volta
        playSound(player, SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), 1.0f, pitch(turn));
        if (player.getRandom().nextDouble() * 100 < chance(turn)) {
            wind(player, turn);
        } else {
            jam(player);
        }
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

    // Voltas que ainda valem: passado o minuto da última volta, a corda desenrola
    private static int currentTurns(ServerPlayer player) {
        Spring spring = WOUND.get(player.getUUID());
        if (spring == null) {
            return 0;
        }
        if (player.level().getGameTime() >= spring.expiresAt()) {
            WOUND.remove(player.getUUID());
            return 0;
        }
        return spring.turns();
    }

    // A volta pegou: Força, Resistência e Velocidade de nível igual ao número de voltas, por 1 minuto
    private static void wind(ServerPlayer player, int turn) {
        WOUND.put(player.getUUID(), new Spring(turn, player.level().getGameTime() + BUFF_TICKS));
        for (Holder<MobEffect> buff : BUFFS) {
            player.addEffect(new MobEffectInstance(buff, BUFF_TICKS, turn - 1));
        }

        // A corda trava no lugar (o estalo da besta carregada) e o corpo de metal responde
        playSound(player, SoundEvents.CROSSBOW_LOADING_END.value(), 1.0f, pitch(turn));
        playSound(player, SoundEvents.IRON_GOLEM_REPAIR, 0.8f, pitch(turn));
        player.serverLevel().sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX(),
                player.getY() + player.getBbHeight() * 0.6, player.getZ(), 6 + 4 * turn, 0.3, 0.4, 0.3, 0.15);
        player.displayClientMessage(Component.literal(turn + "ª volta na corda! Próxima: "
                + PERCENT.format(chance(turn + 1)) + "%").withStyle(ChatFormatting.GOLD), true);
    }

    // A corda travou: os buffs somem, a recarga começa e as peças de metal superaquecem
    private static void jam(ServerPlayer player) {
        Spring spring = WOUND.remove(player.getUUID());
        if (spring != null) {
            removeBuffs(player, spring.turns());
        }
        long now = player.level().getGameTime();
        COOLDOWN_ENDS.put(player.getUUID(), now + COOLDOWN_TICKS);
        OVERHEAT_ENDS.put(player.getUUID(), now + OVERHEAT_TICKS);
        // O primeiro dano já sai na hora, como no fogo vanilla; os outros vêm a cada segundo em onPlayerTick
        player.hurt(player.damageSources().source(OVERHEAT), OVERHEAT_DAMAGE);

        // A corda arrebentando (o som de uma ferramenta quebrando) e o metal estourando de calor
        playSound(player, SoundEvents.ITEM_BREAK, 1.0f, 0.6f);
        playSound(player, SoundEvents.FIRECHARGE_USE, 1.0f, 0.8f);
        ServerLevel level = player.serverLevel();
        double y = player.getY() + player.getBbHeight() * 0.6;
        level.sendParticles(ParticleTypes.LAVA, player.getX(), y, player.getZ(), 8, 0.2, 0.2, 0.2, 0.0);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, player.getX(), y, player.getZ(), 12, 0.3, 0.4, 0.3, 0.02);
        level.sendParticles(ParticleTypes.FLAME, player.getX(), y, player.getZ(), 20, 0.3, 0.4, 0.3, 0.05);
        player.displayClientMessage(Component.literal("A corda travou! Seu coração superaqueceu")
                .withStyle(ChatFormatting.RED), true);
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

    private static boolean isOverheated(ServerPlayer player) {
        Long end = OVERHEAT_ENDS.get(player.getUUID());
        return end != null && player.level().getGameTime() < end;
    }

    // Durante o superaquecimento: dano a cada segundo, fumaça e brasas saindo do corpo; molhado (água, chuva ou bolhas)
    // o metal quente chia como lava encostando na água e solta vapor no lugar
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
        if (left % 20 == 0 && left < OVERHEAT_TICKS) {
            player.hurt(player.damageSources().source(OVERHEAT), OVERHEAT_DAMAGE);
        }
        if (left % 2 != 0) {
            return;
        }

        ServerLevel level = player.serverLevel();
        double y = player.getY() + player.getBbHeight() * 0.6;
        if (player.isInWaterRainOrBubble()) {
            level.sendParticles(ParticleTypes.CLOUD, player.getX(), y, player.getZ(), 2, 0.25, 0.4, 0.25, 0.02);
            level.sendParticles(ParticleTypes.WHITE_SMOKE, player.getX(), y, player.getZ(), 2, 0.25, 0.4, 0.25, 0.02);
            if (left % 10 == 0) {
                RandomSource random = player.getRandom();
                playSound(player, SoundEvents.LAVA_EXTINGUISH, 0.5f, 2.6f + (random.nextFloat() - random.nextFloat()) * 0.8f);
            }
        } else {
            level.sendParticles(ParticleTypes.SMOKE, player.getX(), y, player.getZ(), 2, 0.25, 0.4, 0.25, 0.01);
            if (left % 6 == 0) {
                level.sendParticles(ParticleTypes.LAVA, player.getX(), y, player.getZ(), 1, 0.2, 0.3, 0.2, 0.0);
            }
        }
    }

    // Golpe corpo a corpo (soco ou arma) do Pinóquio superaquecido que acertou: o alvo pega fogo e fica sem se curar
    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        DamageSource source = event.getSource();
        LivingEntity target = event.getEntity();
        if (!source.is(DamageTypes.PLAYER_ATTACK) || !(source.getEntity() instanceof ServerPlayer player)
                || target == player || !isOverheated(player)
                || (event.getNewDamage() <= 0 && event.getReduction(DamageContainer.Reduction.ABSORPTION) <= 0)) {
            return;
        }
        target.igniteForTicks(TARGET_FIRE_TICKS);
        target.addEffect(new MobEffectInstance(EfeitosRegistry.HEAL_CUT, HEAL_CUT_TICKS), player);
        player.serverLevel().sendParticles(ParticleTypes.FLAME, target.getX(), target.getY() + target.getBbHeight() * 0.5,
                target.getZ(), 10, 0.25, 0.3, 0.25, 0.02);
    }

    private static float pitch(int turn) {
        return Math.min(2.0f, 0.8f + 0.1f * turn);
    }

    private static void playSound(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
    }

    private static long remainingCooldown(ServerPlayer player) {
        Long end = COOLDOWN_ENDS.get(player.getUUID());
        return end == null ? 0 : Math.max(0, end - player.level().getGameTime());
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
    }
}
