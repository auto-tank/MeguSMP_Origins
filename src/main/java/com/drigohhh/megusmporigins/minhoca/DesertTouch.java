package com.drigohhh.megusmporigins.minhoca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.minhoca.MinhocaRegistry;
import com.drigohhh.megusmporigins.skillclock.Cooldowns;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.level.BlockDropsEvent;

// O toque da forma Deserta (nível 25): os minérios que ela minera nesta forma saem como se a ferramenta tivesse Fortuna II
// (III no nível 35) ou Toque Suave, o que ela escolher na roda do Adaptar... A primeira escolha é de graça; trocar custa 4
// níveis e 8 lápis-lazúli, e nunca se isso a tirasse do nível 25. No nível 40 trocar é de graça, uma vez por minuto.
// Os drops são refeitos com a ferramenta já encantada (BlockDropsEvent): vale para os minérios de qualquer mod (#c:ores).
// Uma ferramenta que já tem mais do que isso fica como está.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class DesertTouch {
    public static final int NONE = 0;
    public static final int FORTUNE = 1;
    public static final int SILK_TOUCH = 2;
    public static final int LEVEL_COST = 4;
    public static final int LAPIS_COST = 8;
    private static final int STAGE = 5;
    private static final int BETTER_STAGE = 7;
    private static final int FREE_STAGE = 8;
    private static final Cooldowns SWITCH_COOLDOWN = new Cooldowns();

    private DesertTouch() {}

    // Para a roda: -1 = ainda não liberado (ou em outra forma); senão, o toque atual
    static int state(ServerPlayer player) {
        return CosmicWorm.isForm(player, WormForm.DESERT) && WormStage.of(player) >= STAGE
                ? player.getData(MinhocaRegistry.TOUCH) : -1;
    }

    // O botão da roda (WormChoicePayload)
    public static void choose(ServerPlayer player, int touch) {
        int current = state(player);
        if (current < 0 || touch != FORTUNE && touch != SILK_TOUCH || touch == current) {
            return;
        }
        int stage = WormStage.of(player);
        if (current != NONE && !player.isCreative()) {
            if (stage >= FREE_STAGE) {
                long left = SWITCH_COOLDOWN.remaining(player);
                if (left > 0) {
                    refuse(player, Component.translatable("message.megusmp_origins.worm.touch_cooldown", (left + 19) / 20));
                    return;
                }
            } else {
                if (player.experienceLevel - LEVEL_COST < WormStage.level(STAGE)) {
                    refuse(player, Component.translatable("message.megusmp_origins.worm.touch_levels", LEVEL_COST,
                            WormStage.level(STAGE)));
                    return;
                }
                Inventory inventory = player.getInventory();
                if (inventory.countItem(Items.LAPIS_LAZULI) < LAPIS_COST) {
                    refuse(player, Component.translatable("message.megusmp_origins.worm.touch_lapis", LAPIS_COST));
                    return;
                }
                inventory.clearOrCountMatchingItems(stack -> stack.is(Items.LAPIS_LAZULI), LAPIS_COST,
                        player.inventoryMenu.getCraftSlots());
                player.giveExperienceLevels(-LEVEL_COST);
            }
        }
        if (stage >= FREE_STAGE) {
            SWITCH_COOLDOWN.start(player, 60 * 20);
        }
        player.setData(MinhocaRegistry.TOUCH, touch);
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENCHANTMENT_TABLE_USE,
                SoundSource.PLAYERS, 0.8f, 1.0f);
        player.displayClientMessage(Component.translatable(touch == FORTUNE ? "message.megusmp_origins.worm.touch_fortune"
                : "message.megusmp_origins.worm.touch_silk").withColor(WormForm.DESERT.color), true);
    }

    private static void refuse(ServerPlayer player, Component text) {
        player.displayClientMessage(text.copy().withStyle(ChatFormatting.RED), true);
    }

    // HIGHEST: antes de quem mexe nos drops prontos (ímãs, auto-fundição)
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onBlockDrops(BlockDropsEvent event) {
        if (!(event.getBreaker() instanceof ServerPlayer player) || !event.getState().is(Tags.Blocks.ORES)) {
            return;
        }
        int touch = state(player);
        if (touch <= NONE) {
            return;
        }
        ServerLevel level = event.getLevel();
        ResourceKey<Enchantment> key = touch == FORTUNE ? Enchantments.FORTUNE : Enchantments.SILK_TOUCH;
        Holder<Enchantment> enchantment = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(key);
        int wanted = touch == FORTUNE ? WormStage.of(player) >= BETTER_STAGE ? 3 : 2 : 1;
        ItemStack tool = event.getTool();
        if (tool.isEmpty() || tool.getEnchantmentLevel(enchantment) >= wanted) {
            return;
        }
        ItemStack enchanted = tool.copy();
        enchanted.enchant(enchantment, wanted);
        event.getDrops().clear();
        Vec3 center = event.getPos().getCenter();
        for (ItemStack drop : Block.getDrops(event.getState(), level, event.getPos(), event.getBlockEntity(), player, enchanted)) {
            ItemEntity item = new ItemEntity(level, center.x, center.y - 0.25, center.z, drop);
            item.setDefaultPickUpDelay();
            event.getDrops().add(item);
        }
        if (touch == SILK_TOUCH) {
            event.setDroppedExperience(0);
        }
    }
}
