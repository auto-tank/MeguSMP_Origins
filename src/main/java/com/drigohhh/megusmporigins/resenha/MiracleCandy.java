package com.drigohhh.megusmporigins.resenha;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.resenha.MiracleCandyRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.CandleCakeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.StatAwardEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Doce Milagroso (resenha): comer um doce deixa o Megalodon respirar na terra por 5 min (Megalodon.tickBreath).
// - Os doces são só o bolo, o biscoito, a torta de abóbora e o mel na garrafa (SWEETS).
// - Cada um tem a sua recarga de 10 min, na recarga de item do vanilla (a sombra na hotbar, como no guano): o vanilla
//   já recusa comer o biscoito, a torta e o mel em recarga. O bolo se come como bloco, então a fatia é recusada aqui
//   (onRightClickBlock), e a recarga fica no item do bolo (enquanto ela corre, nem colocar bolo dá).
// - Os efeitos somam: comer um de cada empilha 5 min por doce (até 20 min).
// - A recarga e o aviso no tooltip ficam em client/MiracleCandyTooltip.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class MiracleCandy {
    public static final int COOLDOWN_TICKS = 10 * 60 * 20;
    private static final int EFFECT_TICKS = 5 * 60 * 20;
    public static final List<Item> SWEETS = List.of(Items.CAKE, Items.COOKIE, Items.PUMPKIN_PIE, Items.HONEY_BOTTLE);

    private MiracleCandy() {}

    public static boolean isSweet(ItemStack stack) {
        return !stack.isEmpty() && SWEETS.contains(stack.getItem());
    }

    public static boolean hasSweetTooth(Player player) {
        return player.getAttributeValue(MiracleCandyRegistry.SWEET_TOOTH) > 0;
    }

    // Biscoito, torta e mel: nos dois lados, para o cliente não tentar comer de novo antes de o pacote da recarga chegar
    @SubscribeEvent
    public static void onFinishEating(LivingEntityUseItemEvent.Finish event) {
        if (event.getEntity() instanceof Player player && isSweet(event.getItem()) && hasSweetTooth(player)) {
            eatSweet(player, event.getItem().getItem());
        }
    }

    // Bolo: a fatia comida (também a do bolo com vela) dá a estatística de fatia de bolo
    @SubscribeEvent
    public static void onStat(StatAwardEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && hasSweetTooth(player)
                && event.getStat().getType() == Stats.CUSTOM && Stats.EAT_CAKE_SLICE.equals(event.getStat().getValue())) {
            eatSweet(player, Items.CAKE);
        }
    }

    // Bolo em recarga: não come a fatia (como de barriga cheia; o item da mão segue normal). Nos dois lados.
    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        BlockState state = event.getLevel().getBlockState(event.getPos());
        if (!(state.getBlock() instanceof CakeBlock || state.getBlock() instanceof CandleCakeBlock)
                || !hasSweetTooth(player) || !player.getCooldowns().isOnCooldown(Items.CAKE)) {
            return;
        }
        // Agachado com algo na mão, o vanilla nem usa o bloco
        boolean handsFull = !player.getItemInHand(InteractionHand.MAIN_HAND).isEmpty()
                || !player.getItemInHand(InteractionHand.OFF_HAND).isEmpty();
        if (player.isSecondaryUseActive() && handsFull) {
            return;
        }
        event.setUseBlock(TriState.FALSE);
        if (event.getLevel().isClientSide && event.getHand() == InteractionHand.MAIN_HAND && player.canEat(false)) {
            player.displayClientMessage(cooldownMessage(), true);
        }
    }

    private static void eatSweet(Player player, Item sweet) {
        player.getCooldowns().addCooldown(sweet, COOLDOWN_TICKS);
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        MobEffectInstance current = serverPlayer.getEffect(MiracleCandyRegistry.MIRACLE_CANDY);
        int duration = EFFECT_TICKS + (current != null ? current.getDuration() : 0);
        serverPlayer.removeEffect(MiracleCandyRegistry.MIRACLE_CANDY);
        serverPlayer.addEffect(new MobEffectInstance(MiracleCandyRegistry.MIRACLE_CANDY, duration, 0, false, false, true));

        Map<ResourceLocation, Long> eaten = new HashMap<>(serverPlayer.getData(MiracleCandyRegistry.SWEETS_EATEN));
        eaten.put(BuiltInRegistries.ITEM.getKey(sweet), serverPlayer.level().getGameTime());
        serverPlayer.setData(MiracleCandyRegistry.SWEETS_EATEN, eaten);
    }

    public static Component cooldownMessage() {
        return Component.translatable("item.megusmp_origins.miracle_candy.cooldown").withStyle(ChatFormatting.RED);
    }

    // A recarga do vanilla não fica salva nem passa para o corpo novo: volta com o que falta
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        restoreCooldowns(event.getEntity());
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        restoreCooldowns(event.getEntity());
    }

    private static void restoreCooldowns(Player player) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        long now = serverPlayer.level().getGameTime();
        serverPlayer.getData(MiracleCandyRegistry.SWEETS_EATEN).forEach((id, eaten) -> {
            long left = eaten + COOLDOWN_TICKS - now;
            // left acima da recarga inteira: o tempo do mundo voltou, então não trava o doce
            if (left > 0 && left <= COOLDOWN_TICKS) {
                BuiltInRegistries.ITEM.getOptional(id)
                        .ifPresent(sweet -> serverPlayer.getCooldowns().addCooldown(sweet, (int) left));
            }
        });
    }
}
