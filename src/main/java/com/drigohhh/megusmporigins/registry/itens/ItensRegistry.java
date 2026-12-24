package com.drigohhh.megusmporigins.registry.itens;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.item.itens.YgvarCrystalItem;
import com.drigohhh.megusmporigins.oath.Oath;
import com.drigohhh.megusmporigins.registry.abysswalker.AbysswalkerRegistry;
import com.drigohhh.megusmporigins.registry.oath.OathRegistry;
import com.drigohhh.megusmporigins.registry.superiorum.SuperiorUmRegistry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

// Itens exclusivos do MeguSMP Origins: sem receita nem drop, só pelo criativo (aba MeguSMP Origins) ou /give.
// A aba MeguSMP Origins também mostra itens de outras origins (Void Key do Abysswalker, Protetor Solar do Superior Um), o
// que os põe na busca do criativo.
public class ItensRegistry {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MeguSMPOrigins.MODID);
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MeguSMPOrigins.MODID);

    // Raridade RARE deixa o nome ciano; resistente a fogo/lava (explosões ficam no próprio item)
    public static final DeferredItem<YgvarCrystalItem> YGVAR_CRYSTAL = ITEMS.register(
            "ygvar_crystal",
            () -> new YgvarCrystalItem(new Item.Properties().rarity(Rarity.EPIC).fireResistant())
    );

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MEGUSMP_ORIGINS_TAB = CREATIVE_TABS.register(
            "megusmp_origins",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.megusmp_origins"))
                    .icon(() -> YGVAR_CRYSTAL.get().getDefaultInstance())
                    .displayItems((parameters, output) -> {
                        output.accept(YGVAR_CRYSTAL.get());
                        output.accept(AbysswalkerRegistry.VOID_KEY.get());
                        output.accept(SuperiorUmRegistry.SUNSCREEN.get());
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
