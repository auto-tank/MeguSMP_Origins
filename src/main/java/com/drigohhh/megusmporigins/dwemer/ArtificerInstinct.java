package com.drigohhh.megusmporigins.dwemer;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.dwemer.DwemerRegistry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.event.enchanting.GetEnchantmentLevelEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

// Instinto do Artífice Dwemer: com uma picareta na mão principal, o Dwemer minera como se ela tivesse 3 níveis a mais
// de Eficiência e de Fortuna: sem os encantamentos vira Eficiência III e Fortuna III, com Fortuna II vira Fortuna V.
// Conta como picareta o que está na tag minecraft:pickaxes ou o que minera como uma (ferramentas de outros mods).
// - Eficiência: a mesma eficiência de mineração que o encantamento dá (nível² + 1), então, como ele, só acelera os
//   blocos em que a picareta já é a ferramenta certa. O modificador é a diferença entre o nível somado e o que a
//   picareta já dá. Roda nos dois lados, como os encantamentos: o cliente calcula a quebra sem esperar o servidor.
// - Fortuna: só nos blocos que ele quebra. O BreakEvent marca a quebra e, até os drops saírem, quem pergunta o nível de
//   Fortuna da picareta (a tabela de drops do minério) recebe 3 a mais. A picareta em si não muda, então a dica do
//   item continua mostrando só os encantamentos dela.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class ArtificerInstinct {
    private static final int EXTRA_LEVELS = 3;
    private static final ResourceLocation EFFICIENCY_ID =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "artificer_instinct_efficiency");

    // Ligado entre o BreakEvent de um bloco quebrado pelo Dwemer com picareta e os drops dele. Por thread: no
    // singleplayer o cliente e o servidor dividem as mesmas classes.
    private static final ThreadLocal<Boolean> BOOSTED_BREAK = ThreadLocal.withInitial(() -> false);

    private ArtificerInstinct() {}

    public static boolean hasArtificerInstinct(Player player) {
        return player.getAttributeValue(DwemerRegistry.ARTIFICER_INSTINCT) > 0;
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Pre event) {
        Player player = event.getEntity();
        AttributeInstance efficiency = player.getAttribute(Attributes.MINING_EFFICIENCY);
        if (efficiency == null) {
            return;
        }
        ItemStack held = player.getMainHandItem();
        double bonus = 0;
        if (hasArtificerInstinct(player) && isPickaxe(held)) {
            int level = efficiencyLevel(player, held);
            bonus = efficiencyBonus(level + EXTRA_LEVELS) - efficiencyBonus(level);
        }

        AttributeModifier current = efficiency.getModifier(EFFICIENCY_ID);
        if (bonus == 0) {
            if (current != null) {
                efficiency.removeModifier(EFFICIENCY_ID);
            }
        } else if (current == null || current.amount() != bonus) {
            efficiency.addOrUpdateTransientModifier(
                    new AttributeModifier(EFFICIENCY_ID, bonus, AttributeModifier.Operation.ADD_VALUE));
        }
    }

    // ===== Fortuna =====

    // Por último: se outro mod (proteção de terreno) cancelar a quebra, não marca nada
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreak(BlockEvent.BreakEvent event) {
        Player player = event.getPlayer();
        BOOSTED_BREAK.set(!event.isCanceled() && hasArtificerInstinct(player) && isPickaxe(player.getMainHandItem()));
    }

    // O vanilla minera com uma cópia da picareta, então aqui vale qualquer picareta enquanto a quebra está marcada
    @SubscribeEvent
    public static void onEnchantmentLevel(GetEnchantmentLevelEvent event) {
        if (!BOOSTED_BREAK.get() || !isPickaxe(event.getStack())) {
            return;
        }
        // Sem alvo é a lista de todos os encantamentos: a Fortuna somada entra nela também
        if (event.getTargetEnchant() != null && !event.isTargetting(Enchantments.FORTUNE)) {
            return;
        }
        event.getHolder(Enchantments.FORTUNE).ifPresent(fortune -> {
            ItemEnchantments.Mutable enchantments = event.getEnchantments();
            enchantments.set(fortune, enchantments.getLevel(fortune) + EXTRA_LEVELS);
        });
    }

    // Os drops já saíram com a Fortuna somada
    @SubscribeEvent
    public static void onDrops(BlockDropsEvent event) {
        BOOSTED_BREAK.set(false);
    }

    // Quebras que não deram drop nenhum (bloco que pede outra ferramenta, criativo) não chegam ao BlockDropsEvent
    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        BOOSTED_BREAK.set(false);
    }

    private static boolean isPickaxe(ItemStack stack) {
        return stack.is(ItemTags.PICKAXES) || stack.canPerformAction(ItemAbilities.PICKAXE_DIG);
    }

    private static int efficiencyLevel(Player player, ItemStack stack) {
        return EnchantmentHelper.getItemEnchantmentLevel(
                player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.EFFICIENCY),
                stack);
    }

    // O que o encantamento Eficiência soma à eficiência de mineração
    private static int efficiencyBonus(int level) {
        return level > 0 ? level * level + 1 : 0;
    }
}
