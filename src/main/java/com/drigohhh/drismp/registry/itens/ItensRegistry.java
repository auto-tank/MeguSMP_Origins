package com.drigohhh.drismp.registry.itens;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.item.itens.YgvarCrystalItem;
import com.drigohhh.drismp.oath.Oath;
import com.drigohhh.drismp.registry.abysswalker.AbysswalkerRegistry;
import com.drigohhh.drismp.registry.oath.OathRegistry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

// Itens exclusivos do DriSMP: sem receita nem drop, só pelo criativo (aba DriSMP) ou /give.
// A aba DriSMP também mostra itens de outras origins (Void Key do Abysswalker), o que os põe na busca do criativo.
public class ItensRegistry {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(DriSMP.MODID);
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, DriSMP.MODID);

    // Raridade RARE deixa o nome ciano; resistente a fogo/lava (explosões ficam no próprio item)
    public static final DeferredItem<YgvarCrystalItem> YGVAR_CRYSTAL = ITEMS.register(
            "ygvar_crystal",
            () -> new YgvarCrystalItem(new Item.Properties().rarity(Rarity.EPIC).fireResistant())
    );

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> DRISMP_TAB = CREATIVE_TABS.register(
            "drismp",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.drismp"))
                    .icon(() -> YGVAR_CRYSTAL.get().getDefaultInstance())
                    .displayItems((parameters, output) -> {
                        output.accept(YGVAR_CRYSTAL.get());
                        output.accept(AbysswalkerRegistry.VOID_KEY.get());
                        for (Oath oath : Oath.values()) {
                            output.accept(OathRegistry.apple(oath));
                        }
                    })
                    .build()
    );

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        CREATIVE_TABS.register(modBus);
    }
}
