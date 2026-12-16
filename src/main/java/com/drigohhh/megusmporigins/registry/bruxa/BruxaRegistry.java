package com.drigohhh.megusmporigins.registry.bruxa;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.bruxa.BroomEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

// Registros da Bruxa Coração (Locomotiva Espectral, Pacto com Familiar e Wicca Sanguinária)
public class BruxaRegistry {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MeguSMPOrigins.MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);

    // Marca da origem: o power escondido megusmp_origins:bruxa_coracao/marca dá +1 com neoorigins:attribute_modifier
    public static final DeferredHolder<Attribute, Attribute> BRUXA_CORACAO = ATTRIBUTES.register(
            "bruxa_coracao",
            () -> new RangedAttribute("attribute.megusmp_origins.bruxa_coracao", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // A vassoura como item: não sai em nenhuma aba do criativo e não faz nada na mão. Existe para o modelo (feito só
    // com texturas do vanilla, em models/item/witch_broom.json), que a BroomRenderer desenha embaixo da bruxa, e para o
    // ícone da origem
    public static final DeferredItem<Item> WITCH_BROOM = ITEMS.register(
            "witch_broom",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC))
    );

    // A vassoura voando: a caixa cobre a bruxa sentada (para ela não entrar nas paredes e no teto) e o voo é calculado
    // no cliente de quem pilota, como num barco (ver BroomEntity)
    public static final Supplier<EntityType<BroomEntity>> BROOM = ENTITIES.register(
            "witch_broom",
            () -> EntityType.Builder.<BroomEntity>of(BroomEntity::new, MobCategory.MISC)
                    .sized(0.8f, 1.9f)
                    .fireImmune()
                    .clientTrackingRange(10)
                    .updateInterval(1)
                    .build("witch_broom")
    );

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        ENTITIES.register(modBus);
        ATTRIBUTES.register(modBus);
        modBus.addListener(BruxaRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, BRUXA_CORACAO);
    }
}
