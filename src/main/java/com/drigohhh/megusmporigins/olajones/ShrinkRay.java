package com.drigohhh.megusmporigins.olajones;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.olajones.OlajonesRegistry;
import com.drigohhh.megusmporigins.util.Soulbound;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.Unbreakable;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Optional;

// Raio Encolhedor (Olajones Ratão): a arma de encolher do Create: Pocket Sized (pocket:compression_gun), infinita e
// presa a ele. Sem dependência do Pocket: o item é achado pelo ID, e sem o mod instalado nada disso acontece.
// - Infinita: a marca pocket_infinite_fuel no custom_data (do próprio Pocket: o tanque fica sempre cheio e o disparo não
//   gasta levitite) e inquebrável (o feixe não gasta durabilidade).
// - Presa a ele (o mesmo esquema do Caduceus, util/Soulbound): sempre tem uma, e só uma (volta se sumir); não pode ser
//   largada (volta para o inventário) nem guardada em baús; caída no chão some (também na morte, e ele renasce com uma
//   nova); com quem não é Olajones Ratão, ela some.
// A arma dele é marcada com megusmp_origins_shrink_ray no custom_data: outras armas do Pocket não são afetadas.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class ShrinkRay {
    private static final ResourceLocation GUN_ID = ResourceLocation.fromNamespaceAndPath("pocket", "compression_gun");
    private static final String MARK = "megusmp_origins_shrink_ray";
    private static final String INFINITE_FUEL = "pocket_infinite_fuel";
    // De quanto em quanto tempo confere se ele tem uma (e só uma), e se quem não é Olajones está com uma
    private static final int KEEP_INTERVAL = 10;

    private ShrinkRay() {}

    public static boolean isOlajones(Player player) {
        return player.getAttributeValue(OlajonesRegistry.OLAJONES) > 0;
    }

    // O item do Pocket, se ele estiver instalado
    private static Optional<Item> gun() {
        return BuiltInRegistries.ITEM.getOptional(GUN_ID);
    }

    public static boolean isShrinkRay(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        Optional<Item> gun = gun();
        return gun.isPresent() && stack.is(gun.get())
                && stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getBoolean(MARK);
    }

    private static ItemStack create(Item gun) {
        ItemStack stack = new ItemStack(gun);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putBoolean(MARK, true));
        makeInfinite(stack);
        return stack;
    }

    // Sem combustível e sem desgaste (refeito a cada conferida, caso algo tire)
    private static void makeInfinite(ItemStack stack) {
        if (!stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getBoolean(INFINITE_FUEL)) {
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putBoolean(INFINITE_FUEL, true));
        }
        if (!stack.has(DataComponents.UNBREAKABLE)) {
            stack.set(DataComponents.UNBREAKABLE, new Unbreakable(true));
        }
    }

    // ===== O tick =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Optional<Item> gun = gun();
        if (gun.isEmpty()) {
            return;
        }
        if (!isOlajones(player)) {
            if (player.tickCount % KEEP_INTERVAL == 0) {
                Soulbound.removeAll(player, ShrinkRay::isShrinkRay);
            }
            return;
        }
        Soulbound.pullBackFromMenus(player, ShrinkRay::isShrinkRay);
        if (player.tickCount % KEEP_INTERVAL == 0) {
            Soulbound.keepOne(player, ShrinkRay::isShrinkRay, () -> create(gun.get()));
            Inventory inventory = player.getInventory();
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                if (isShrinkRay(inventory.getItem(i))) {
                    makeInfinite(inventory.getItem(i));
                }
            }
        }
    }

    // ===== Não larga e não fica no chão =====

    // Tecla de soltar ou arrastar para fora do inventário: volta para o inventário (sem espaço, keepOne devolve uma nova)
    @SubscribeEvent
    public static void onToss(ItemTossEvent event) {
        ItemStack stack = event.getEntity().getItem();
        if (!isShrinkRay(stack)) {
            return;
        }
        event.setCanceled(true);
        if (event.getPlayer() instanceof ServerPlayer player && isOlajones(player)) {
            player.getInventory().add(stack.copy());
        }
    }

    // Qualquer outro jeito de ir para o chão (a morte, um dispensador...): some
    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof ItemEntity item && isShrinkRay(item.getItem())) {
            event.setCanceled(true);
        }
    }
}
