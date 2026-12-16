package com.drigohhh.megusmporigins.registry.oath;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.item.oath.DivineAppleItem;
import com.drigohhh.megusmporigins.oath.Oath;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.EnumMap;
import java.util.Map;

// Registros dos juramentos (Oath) e das Maçãs Divinas
public class OathRegistry {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MeguSMPOrigins.MODID);
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(BuiltInRegistries.SOUND_EVENT, MeguSMPOrigins.MODID);

    // O juramento do jogador (o número do Deus em Oath; 0 = nenhum): o power de cada Oath dá o valor com
    // neoorigins:attribute_modifier. Sincronizado: todos os clientes pintam o nome dele com a cor do Deus.
    public static final DeferredHolder<Attribute, Attribute> OATH = ATTRIBUTES.register(
            "oath",
            () -> new RangedAttribute("attribute.megusmp_origins.oath", 0.0, 0.0, Oath.values().length).setSyncable(true)
    );

    // O som de quando alguém trai a devoção (o cave2 do vanilla; arquivo em assets/megusmp_origins/sounds.json)
    public static final DeferredHolder<SoundEvent, SoundEvent> BETRAYAL = SOUNDS.register("oath.betrayal",
            () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "oath.betrayal")));

    // As Maçãs Divinas: comem como a maçã encantada (mesma fome, sempre comível, brilho e raridade), mas os efeitos
    // são os de DivineAppleItem. Sem receita nem drop: só os Deuses (a staff) as dão.
    private static final Map<Oath, DeferredItem<DivineAppleItem>> APPLES = new EnumMap<>(Oath.class);

    static {
        FoodProperties food = new FoodProperties.Builder().nutrition(4).saturationModifier(1.2f).alwaysEdible().build();
        for (Oath oath : Oath.values()) {
            APPLES.put(oath, ITEMS.register("divine_apple_" + oath.key, () -> new DivineAppleItem(oath,
                    new Item.Properties().rarity(Rarity.EPIC).food(food).component(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true))));
        }
    }

    public static Item apple(Oath oath) {
        return APPLES.get(oath).get();
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        ATTRIBUTES.register(modBus);
        SOUNDS.register(modBus);
        modBus.addListener(OathRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, OATH);
    }
}
