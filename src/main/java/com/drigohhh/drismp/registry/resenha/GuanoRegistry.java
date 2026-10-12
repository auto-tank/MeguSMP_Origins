package com.drigohhh.drismp.registry.resenha;

import com.drigohhh.drismp.DriSMP;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.food.FoodProperties;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.ModifyDefaultComponentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// Registros do Banquete de Guano (data/drismp/powers/resenha/guano_feast.json)
public class GuanoRegistry {
    public static final ResourceLocation GUANO = ResourceLocation.fromNamespaceAndPath("alexscaves", "guano");

    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, DriSMP.MODID);

    // Marca quem pode comer guano. O power dá +1 com neoorigins:attribute_modifier e, por ser um atributo
    // sincronizado, o cliente também sabe disso e já começa a comer em vez de prever o arremesso.
    public static final DeferredHolder<Attribute, Attribute> GUANO_EATER = ATTRIBUTES.register(
            "guano_eater",
            () -> new RangedAttribute("attribute.drismp.guano_eater", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // Mesma comida da maçã dourada encantada. Os efeitos ficam no power, para só quem o tem recebê-los.
    private static final FoodProperties GUANO_FOOD = new FoodProperties.Builder()
            .nutrition(4)
            .saturationModifier(1.2f)
            .alwaysEdible()
            .build();

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        modBus.addListener(GuanoRegistry::onAttributeModification);
        modBus.addListener(GuanoRegistry::onModifyDefaultComponents);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, GUANO_EATER);
    }

    // Com o componente de comida o vanilla cuida de todo o comer (duração, animação, sons, arroto) nos dois lados.
    // O clique direito do guano continua sendo o arremesso do Alex's Caves; GuanoEating troca isso por comer.
    private static void onModifyDefaultComponents(ModifyDefaultComponentsEvent event) {
        BuiltInRegistries.ITEM.getOptional(GUANO)
                .ifPresent(guano -> event.modify(guano, builder -> builder.set(DataComponents.FOOD, GUANO_FOOD)));
    }
}
