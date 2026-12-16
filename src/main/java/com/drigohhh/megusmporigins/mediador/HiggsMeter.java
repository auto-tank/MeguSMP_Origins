package com.drigohhh.megusmporigins.mediador;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.mediador.MediadorRegistry;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.CandleCakeBlock;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// Medidor de Criticalidade de Higgs (passiva do Mediador Fundamental): a barra de massa virtual, de 0 a 100%, em cima
// da fileira de fome (HiggsClient). Só o Fóton (15%, ver Photon) e o Glúon (30%, ver Gluon) enchem, com fill(); 14s
// sem encher, ela cai 5% por segundo.
// Cheia, ele entra em criticalidade: 80% mais lento, pulo bem baixo, cai devagar e sem dano (Queda Lenta), não consegue
// comer e perde 1 ponto de fome a cada 2s (a saturação primeiro). É quando o Graviton liga e o Glúon fica aprimorado
// (eles perguntam isCritical). A barra fica em 100% até a fome zerar: aí a criticalidade se estabiliza e a barra cai até
// 0 em 20s, sem encher nesse tempo. A barra zera ao morrer.
// O estado e a barra ficam no valor base de atributos sincronizados (ver MediadorRegistry): o cliente desenha a barra
// com eles e sair do jogo não acaba com a criticalidade.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class HiggsMeter {
    public static final double MAX = 100.0;
    public static final int NORMAL = 0;
    public static final int CRITICAL = 1;
    public static final int STABILIZING = 2;

    // A barra cai em passos de 1% (para não mandar o atributo ao cliente todo tick): parada há 14s, 5% por segundo;
    // estabilizando, de 100% a 0 em 20s
    private static final int IDLE_TICKS = 14 * 20;
    private static final double IDLE_DRAIN_PER_SECOND = 5.0;
    private static final int STABILIZE_SECONDS = 20;
    private static final double DRAIN_STEP = 1.0;

    // Na criticalidade: 1 ponto de fome (ou de saturação, que vai primeiro) a cada 2s, -80% de velocidade e o pulo pela
    // metade da força (bem baixo). A Queda Lenta é renovada antes de acabar
    private static final int HUNGER_INTERVAL = 2 * 20;
    private static final ResourceLocation SPEED_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "higgs_critical_speed");
    private static final ResourceLocation JUMP_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "higgs_critical_jump");
    private static final double SPEED_PENALTY = -0.8;
    private static final double JUMP_PENALTY = -0.5;
    private static final int SLOW_FALL_TICKS = 15;

    private HiggsMeter() {}

    // ===== Leitura (vale nos dois lados: os atributos são sincronizados) =====

    public static boolean isMediador(Player player) {
        return player.getAttributeValue(MediadorRegistry.MEDIADOR) > 0;
    }

    public static double higgs(Player player) {
        return player.getAttributeBaseValue(MediadorRegistry.HIGGS);
    }

    public static int state(Player player) {
        return (int) Math.round(player.getAttributeBaseValue(MediadorRegistry.HIGGS_STATE));
    }

    public static boolean isCritical(Player player) {
        return isMediador(player) && state(player) == CRITICAL;
    }

    public static boolean isStabilizing(Player player) {
        return isMediador(player) && state(player) == STABILIZING;
    }

    // ===== Encher =====

    // O Fóton e o Glúon: só enche no estado normal (na criticalidade já está cheia; estabilizando, não enche) e reinicia
    // os 14s. Chegando a 100%, entra em criticalidade
    public static void fill(ServerPlayer player, double amount) {
        if (!isMediador(player) || state(player) != NORMAL) {
            return;
        }
        player.setData(MediadorRegistry.HIGGS_LAST_GAIN, player.level().getGameTime());
        setHiggs(player, higgs(player) + amount);
        if (higgs(player) >= MAX) {
            enterCritical(player);
        }
    }

    private static void enterCritical(ServerPlayer player) {
        setHiggs(player, MAX);
        setState(player, CRITICAL);
        criticalBody(player, true);
        announce(player, SoundEvents.BEACON_ACTIVATE);
        ((ServerLevel) player.level()).sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX(), player.getY() + 1.0,
                player.getZ(), 40, 0.5, 0.8, 0.5, 0.05);
    }

    private static void stabilize(ServerPlayer player) {
        setState(player, STABILIZING);
        criticalBody(player, false);
        announce(player, SoundEvents.BEACON_DEACTIVATE);
    }

    // Todos por perto ouvem, num tom bem grave
    private static void announce(ServerPlayer player, SoundEvent sound) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, 1.0f, 0.5f);
    }

    // ===== O tick =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!isMediador(player)) {
            // Trocou de origem: nada fica para trás
            if (higgs(player) > 0 || state(player) != NORMAL) {
                setHiggs(player, 0.0);
                setState(player, NORMAL);
            }
            criticalBody(player, false);
            return;
        }
        long now = player.level().getGameTime();
        switch (state(player)) {
            case CRITICAL -> critical(player, now);
            case STABILIZING -> {
                criticalBody(player, false);
                if (now % stepTicks(MAX / STABILIZE_SECONDS) == 0) {
                    setHiggs(player, higgs(player) - DRAIN_STEP);
                }
                if (higgs(player) <= 0) {
                    setState(player, NORMAL);
                }
            }
            default -> {
                criticalBody(player, false);
                if (higgs(player) > 0 && now - player.getData(MediadorRegistry.HIGGS_LAST_GAIN) >= IDLE_TICKS
                        && now % stepTicks(IDLE_DRAIN_PER_SECOND) == 0) {
                    setHiggs(player, higgs(player) - DRAIN_STEP);
                }
            }
        }
    }

    // De quantos em quantos ticks cai um passo, para cair perSecond% por segundo
    private static long stepTicks(double perSecond) {
        return Math.max(1, Math.round(20 * DRAIN_STEP / perSecond));
    }

    private static void critical(ServerPlayer player, long now) {
        criticalBody(player, true);
        FoodData food = player.getFoodData();
        if (now % HUNGER_INTERVAL == 0) {
            if (food.getSaturationLevel() > 0) {
                food.setSaturation(Math.max(0.0f, food.getSaturationLevel() - 1.0f));
            } else {
                food.setFoodLevel(Math.max(0, food.getFoodLevel() - 1));
            }
        }
        if (food.getFoodLevel() <= 0) {
            stabilize(player);
        }
    }

    // O peso da massa infinita: lento, quase sem pulo e caindo devagar (sem dano de queda)
    private static void criticalBody(ServerPlayer player, boolean on) {
        modifier(player, Attributes.MOVEMENT_SPEED, SPEED_ID, SPEED_PENALTY, on);
        modifier(player, Attributes.JUMP_STRENGTH, JUMP_ID, JUMP_PENALTY, on);
        if (on) {
            MobEffectInstance slowFall = player.getEffect(MobEffects.SLOW_FALLING);
            if (slowFall == null || (!slowFall.isInfiniteDuration() && slowFall.getDuration() < SLOW_FALL_TICKS / 2)) {
                player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, SLOW_FALL_TICKS, 0, true, false, false));
            }
        }
    }

    private static void modifier(ServerPlayer player, Holder<Attribute> attribute, ResourceLocation id, double amount, boolean on) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        boolean has = instance.getModifier(id) != null;
        if (on && !has) {
            instance.addTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        } else if (!on && has) {
            instance.removeModifier(id);
        }
    }

    private static void setHiggs(ServerPlayer player, double value) {
        AttributeInstance instance = player.getAttribute(MediadorRegistry.HIGGS);
        if (instance != null) {
            instance.setBaseValue(Math.clamp(value, 0.0, MAX));
        }
    }

    private static void setState(ServerPlayer player, int state) {
        AttributeInstance instance = player.getAttribute(MediadorRegistry.HIGGS_STATE);
        if (instance != null) {
            instance.setBaseValue(state);
        }
    }

    // ===== Sem comer na criticalidade =====

    @SubscribeEvent
    public static void onUseStart(LivingEntityUseItemEvent.Start event) {
        if (event.getEntity() instanceof Player player && isCritical(player) && isFood(player, event.getItem())) {
            event.setCanceled(true);
            refuse(player);
        }
    }

    // Começou a comer e entrou em criticalidade no meio
    @SubscribeEvent
    public static void onUseTick(LivingEntityUseItemEvent.Tick event) {
        if (event.getEntity() instanceof Player player && isCritical(player) && isFood(player, event.getItem())) {
            event.setCanceled(true);
            refuse(player);
        }
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Block block = event.getLevel().getBlockState(event.getPos()).getBlock();
        if ((block instanceof CakeBlock || block instanceof CandleCakeBlock) && isCritical(event.getEntity())) {
            event.setUseBlock(TriState.FALSE);
            refuse(event.getEntity());
        }
    }

    private static boolean isFood(Player player, ItemStack stack) {
        return stack.getFoodProperties(player) != null;
    }

    private static void refuse(Player player) {
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.displayClientMessage(Component.literal("Sua massa não deixa você comer"), true);
        }
    }

    // ===== Morte =====

    // O valor base dos atributos passa para o jogador que renasce: a barra zera e a criticalidade acaba na morte
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (event.isWasDeath() && event.getEntity() instanceof ServerPlayer player) {
            setHiggs(player, 0.0);
            setState(player, NORMAL);
        }
    }
}
