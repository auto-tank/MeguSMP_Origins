package com.drigohhh.megusmporigins.megalodon;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.item.oath.DivineAppleItem;
import com.drigohhh.megusmporigins.registry.megalodon.MegalodonRegistry;
import com.drigohhh.megusmporigins.registry.resenha.MiracleCandyRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

// As passivas do Megalodon (o tamanho, a vida e o alcance vêm do power No Topo da Cadeia Alimentar, em JSON):
// - molhado (dentro d'água ou na chuva/neve a céu aberto, ver isWet): Visão Noturna (infinita) e Velocidade I; dentro
//   d'água, Graça do Golfinho (Rei dos Mares). Os efeitos são ambiente e sem partículas, e saem quando ele seca;
// - debaixo d'água ele minera na mesma velocidade que em terra (onBreakSpeed);
// - Peixe: só respira dentro d'água. Na terra seca o ar (as bolhas da barra) acaba em 15s, como embaixo d'água para um
//   jogador comum, e aí ele se afoga; na chuva/neve a céu aberto a mesma barra dura 5 minutos. Na água o ar enche na
//   hora. Feito no LivingBreatheEvent do NeoForge, com o afogamento do vanilla; só o servidor desconta o ar (o cliente mostra o que ele manda). A poção
//   de Respiração Aquática, o Poder do Conduíte e o Doce Milagroso (resenha/MiracleCandy) deixam ele respirar fora
//   d'água;
// - toda comida dá metade da fome e da saturação (os efeitos dela não mudam); as Maçãs Divinas, que são bênçãos dos
//   Deuses, ficam inteiras;
// - depois do dash do Rei dos Mares (SeaKing.markDashed), a próxima queda não dá dano.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Megalodon {
    // Por tick, na chuva: 1 de ar a cada RAIN_DRAIN_INTERVAL ticks (300 de ar = 5 minutos)
    private static final int RAIN_DRAIN_INTERVAL = 20;
    private static final int EFFECT_INTERVAL = 10;
    private static final int SHORT_EFFECT_TICKS = 60;
    private static final int SHORT_EFFECT_REFRESH = 40;

    // Só no servidor: o desconto de ar de cada jogador ({gameTime do último evento, gameTime do último ar perdido})
    private static final Map<Player, long[]> DRAIN = new WeakHashMap<>();
    // Só no servidor: a fome e a saturação antes de terminar de comer
    private static final Map<UUID, float[]> BEFORE_EATING = new HashMap<>();
    // Só no servidor: quem deu o dash e ainda não pousou → gameTime do dash
    private static final Map<UUID, Long> DASHED = new HashMap<>();

    private Megalodon() {}

    public static boolean isMegalodon(Player player) {
        return player.getAttributeValue(MegalodonRegistry.MEGALODON) > 0.5;
    }

    // Dentro d'água ou na chuva/neve
    public static boolean isWet(Entity entity) {
        return entity.isInWater() || inRain(entity);
    }

    // Chovendo ou nevando onde está a cabeça, a céu aberto (o isRainingAt do vanilla não conta a neve)
    public static boolean inRain(Entity entity) {
        Level level = entity.level();
        if (!level.isRaining()) {
            return false;
        }
        BlockPos pos = BlockPos.containing(entity.getX(), entity.getEyeY(), entity.getZ());
        if (!level.canSeeSky(pos) || level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, pos).getY() > pos.getY()) {
            return false;
        }
        return level.getBiome(pos).value().getPrecipitationAt(pos) != Biome.Precipitation.NONE;
    }

    static void markDashed(ServerPlayer player) {
        DASHED.put(player.getUUID(), player.level().getGameTime());
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (!isMegalodon(player)) {
            return;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            if (player.tickCount % EFFECT_INTERVAL == 0) {
                tickEffects(serverPlayer);
            }
            Long dashed = DASHED.get(player.getUUID());
            if (dashed != null && player.level().getGameTime() - dashed > 5 && (player.onGround() || player.isInWater())) {
                DASHED.remove(player.getUUID());
            }
        }
    }

    // ===== Peixe =====

    // O NeoForge decide aqui, nos dois lados (o cliente prevê o ar do próprio jogador), se ele respira e quanto ar perde
    // ou ganha neste tick; o afogamento (ar em -20: 1 coração e o ar volta a 0) fica com ele, como o vanilla
    @SubscribeEvent
    public static void onBreathe(LivingBreatheEvent event) {
        if (!(event.getEntity() instanceof Player player) || !isMegalodon(player) || player.getAbilities().invulnerable) {
            return;
        }
        if (player.isUnderWater()) {
            event.setCanBreathe(true);
            event.setRefillAirAmount(player.getMaxAirSupply());
        } else if (player.hasEffect(MobEffects.WATER_BREATHING) || player.hasEffect(MobEffects.CONDUIT_POWER)
                || player.hasEffect(MiracleCandyRegistry.MIRACLE_CANDY)) {
            event.setCanBreathe(true);
        } else {
            event.setCanBreathe(false);
            event.setConsumeAirAmount(airToConsume(player));
        }
    }

    // Quanto ar ele perde agora: 1 por tick na terra seca, 1 a cada RAIN_DRAIN_INTERVAL ticks na chuva. Contado pelo
    // relógio do mundo e no máximo uma vez por tick (se o evento vier de novo no mesmo tick, não desconta de novo).
    // Só o servidor desconta: o cliente não prevê nada e as bolhas mostram o ar que o servidor manda (prevendo, o
    // cliente se adiantava e as bolhas acabavam antes da hora, sem o dano)
    private static int airToConsume(Player player) {
        if (player.level().isClientSide) {
            return 0;
        }
        long now = player.level().getGameTime();
        long[] state = DRAIN.computeIfAbsent(player, p -> new long[]{Long.MIN_VALUE, Long.MIN_VALUE});
        if (state[0] == now) {
            return 0;
        }
        state[0] = now;
        if (!inRain(player)) {
            state[1] = now;
            return 1;
        }
        if (now - state[1] >= RAIN_DRAIN_INTERVAL) {
            state[1] = now;
            return 1;
        }
        return 0;
    }

    // ===== Rei dos Mares: os efeitos de quem está molhado =====

    private static void tickEffects(ServerPlayer player) {
        boolean wet = isWet(player);
        keepNightVision(player, wet);
        keep(player, MobEffects.MOVEMENT_SPEED, wet, SHORT_EFFECT_TICKS, SHORT_EFFECT_REFRESH);
        keep(player, MobEffects.DOLPHINS_GRACE, player.isInWater(), SHORT_EFFECT_TICKS, SHORT_EFFECT_REFRESH);
    }

    // A Visão Noturna é infinita enquanto ele está molhado (sem contagem nem a piscada do fim) e sai assim que ele seca.
    // Só tira a que foi dada aqui (infinita, ambiente, sem partículas, com ícone, nível I): uma poção, um sinalizador ou a
    // do Cordeiro de Deus (sem ícone) ficam. Uma poção que ele já tenha não é trocada (senão sumiria quando ele secasse);
    // quando ela acaba, entra a infinita. A de 20s das versões antigas (ambiente e sem partículas) vira infinita na hora
    private static void keepNightVision(ServerPlayer player, boolean on) {
        MobEffectInstance current = player.getEffect(MobEffects.NIGHT_VISION);
        boolean ours = current != null && current.isInfiniteDuration() && current.isAmbient() && !current.isVisible()
                && current.showIcon() && current.getAmplifier() == 0;
        if (on) {
            if (current == null || (!current.isInfiniteDuration() && current.isAmbient() && !current.isVisible()
                    && current.getAmplifier() == 0)) {
                player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, MobEffectInstance.INFINITE_DURATION, 0,
                        true, false, true));
            }
        } else if (ours) {
            player.removeEffect(MobEffects.NIGHT_VISION);
        }
    }

    // Mantém o efeito enquanto on; sem on, tira só o que foi dado aqui (ambiente, sem partículas, nível I e no máximo
    // com a duração daqui): uma poção ou um sinalizador ficam
    private static void keep(ServerPlayer player, Holder<MobEffect> effect, boolean on, int ticks, int refresh) {
        MobEffectInstance current = player.getEffect(effect);
        if (on) {
            if (current == null || (current.getAmplifier() == 0 && current.getDuration() < refresh)) {
                player.addEffect(new MobEffectInstance(effect, ticks, 0, true, false, true));
            }
        } else if (current != null && current.isAmbient() && !current.isVisible() && current.getAmplifier() == 0
                && current.getDuration() <= ticks) {
            player.removeEffect(effect);
        }
    }

    // ===== No Topo da Cadeia Alimentar: metade da comida =====

    // Fica a fome e a saturação de antes de terminar de comer (o último tick de uso vem logo antes do Finish)
    @SubscribeEvent
    public static void onUseTick(LivingEntityUseItemEvent.Tick event) {
        if (event.getEntity() instanceof ServerPlayer player && isMegalodon(player)
                && event.getItem().getFoodProperties(player) != null) {
            FoodData food = player.getFoodData();
            BEFORE_EATING.put(player.getUUID(), new float[]{food.getFoodLevel(), food.getSaturationLevel()});
        }
    }

    @SubscribeEvent
    public static void onFinishEating(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        float[] before = BEFORE_EATING.remove(player.getUUID());
        ItemStack stack = event.getItem();
        FoodProperties properties = stack.getFoodProperties(player);
        if (before == null || properties == null || !isMegalodon(player) || stack.getItem() instanceof DivineAppleItem) {
            return;
        }
        // Como o vanilla faria (FoodData.eat), com metade da fome e da saturação
        int nutrition = properties.nutrition() - properties.nutrition() / 2;
        int foodLevel = Math.min((int) before[0] + nutrition, 20);
        float saturation = Math.min(before[1] + properties.saturation() / 2.0f, foodLevel);
        FoodData food = player.getFoodData();
        food.setFoodLevel(foodLevel);
        food.setSaturation(saturation);
    }

    // ===== Peixe: minera debaixo d'água como em terra =====

    // O vanilla (Player.getDigSpeed) divide a velocidade por 5 com a cabeça na água (o atributo de mineração submersa,
    // 0.2, que a Afinidade Aquática sobe para 1) e por mais 5 fora do chão (nadando ou boiando). Aqui as duas penalidades
    // são desfeitas: debaixo d'água ele quebra blocos na mesma velocidade que em terra firme. Roda nos dois lados, com a
    // mesma conta
    @SubscribeEvent
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        Player player = event.getEntity();
        if (!player.isInWater() || !isMegalodon(player)) {
            return;
        }
        float speed = event.getNewSpeed();
        if (player.isEyeInFluidType(NeoForgeMod.WATER_TYPE.value())) {
            double submerged = player.getAttributeValue(Attributes.SUBMERGED_MINING_SPEED);
            if (submerged > 0.0 && submerged < 1.0) {
                speed /= (float) submerged;
            }
        }
        if (!player.onGround()) {
            speed *= 5.0f;
        }
        event.setNewSpeed(speed);
    }

    // ===== Depois do dash, sem dano de queda =====

    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && DASHED.remove(player.getUUID()) != null) {
            event.setDamageMultiplier(0.0f);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        BEFORE_EATING.remove(event.getEntity().getUUID());
        DASHED.remove(event.getEntity().getUUID());
    }
}
