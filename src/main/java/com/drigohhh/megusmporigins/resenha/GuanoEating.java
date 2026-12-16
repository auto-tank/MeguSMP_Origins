package com.drigohhh.megusmporigins.resenha;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.resenha.GuanoRegistry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// O guano é um item de arremessar do Alex's Caves. Quem tem o Banquete de Guano come em vez de arremessar.
// - O guano não é comida para ninguém (nem no AppleSkin): a comida (GuanoRegistry.GUANO_FOOD) é posta na pilha só
//   quando quem tem o Banquete começa a comer, nos dois lados, e daí o vanilla cuida de todo o comer (duração,
//   animação, partículas, sons, arroto). Ela sai ao terminar ou parar de comer. Se a pilha sair da mão no meio
//   (trocar de espaço, jogar no chão), a limpeza de cada tick e a do item jogado tiram a comida dela.
// - Depois de comer, o guano entra na recarga de item do vanilla (a mesma da pérola do End, com a sombra na hotbar):
//   o vanilla já recusa usar um item em recarga antes deste evento, nos dois lados, então nem comer nem arremessar.
// - Quem tem o Banquete vê no tooltip que dá para comer (client/GuanoTooltip).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class GuanoEating {
    private static final int COOLDOWN_TICKS = 5 * 60 * 20;

    private GuanoEating() {}

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        Player player = event.getEntity();
        ItemStack stack = event.getItemStack();
        if (!isGuano(stack) || !canEatGuano(player)) {
            return;
        }
        stack.set(DataComponents.FOOD, GuanoRegistry.GUANO_FOOD);
        player.startUsingItem(event.getHand());
        if (!player.isUsingItem()) {
            // Outro mod cancelou o comer: segue o guano normal
            stack.remove(DataComponents.FOOD);
            return;
        }
        event.setCancellationResult(InteractionResult.CONSUME);
        event.setCanceled(true);
    }

    // Nos dois lados, para o cliente não tentar comer de novo antes de o pacote da recarga chegar
    @SubscribeEvent
    public static void onFinishEating(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof Player player) || !isGuano(event.getItem())) {
            return;
        }
        // O que sobrou da pilha volta a ser guano comum
        stripFood(event.getResultStack());
        if (!canEatGuano(player)) {
            return;
        }
        player.getCooldowns().addCooldown(event.getItem().getItem(), COOLDOWN_TICKS);
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.setData(GuanoRegistry.GUANO_EATEN, serverPlayer.level().getGameTime());
        }
    }

    @SubscribeEvent
    public static void onStopEating(LivingEntityUseItemEvent.Stop event) {
        stripFood(event.getItem());
    }

    // Guano com comida fora da boca (trocou de espaço no meio, perdeu a origem, pegou do chão...): volta ao normal.
    // Só no servidor, que manda a pilha certa ao cliente.
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ItemStack eating = player.isUsingItem() ? player.getUseItem() : ItemStack.EMPTY;
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack != eating) {
                stripFood(stack);
            }
        }
        stripFood(player.containerMenu.getCarried());
    }

    @SubscribeEvent
    public static void onToss(ItemTossEvent event) {
        stripFood(event.getEntity().getItem());
    }

    // A recarga do vanilla não fica salva nem passa para o corpo novo: volta com o que falta
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        restoreCooldown(event.getEntity());
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        restoreCooldown(event.getEntity());
    }

    private static void restoreCooldown(Player player) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        long eaten = serverPlayer.getData(GuanoRegistry.GUANO_EATEN);
        long left = eaten + COOLDOWN_TICKS - serverPlayer.level().getGameTime();
        // left acima da recarga inteira: o tempo do mundo voltou, então não trava o guano
        if (eaten == 0L || left <= 0 || left > COOLDOWN_TICKS) {
            return;
        }
        BuiltInRegistries.ITEM.getOptional(GuanoRegistry.GUANO)
                .ifPresent(guano -> serverPlayer.getCooldowns().addCooldown(guano, (int) left));
    }

    private static void stripFood(ItemStack stack) {
        if (stack.has(DataComponents.FOOD) && isGuano(stack)) {
            stack.remove(DataComponents.FOOD);
        }
    }

    public static boolean isGuano(ItemStack stack) {
        return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(GuanoRegistry.GUANO);
    }

    public static boolean canEatGuano(Player player) {
        return player.getAttributeValue(GuanoRegistry.GUANO_EATER) > 0;
    }
}
