package com.drigohhh.megusmporigins.registry.resenha;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.food.FoodProperties;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

// Registros do Banquete de Guano (data/megusmp_origins/powers/resenha/guano_feast.json)
public class GuanoRegistry {
    public static final ResourceLocation GUANO = ResourceLocation.fromNamespaceAndPath("alexscaves", "guano");

    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);

    // Marca quem pode comer guano. O power dá +1 com neoorigins:attribute_modifier e, por ser um atributo
    // sincronizado, o cliente também sabe disso e já começa a comer em vez de prever o arremesso.
    public static final DeferredHolder<Attribute, Attribute> GUANO_EATER = ATTRIBUTES.register(
            "guano_eater",
            () -> new RangedAttribute("attribute.megusmp_origins.guano_eater", 0.0, 0.0, 1.0).setSyncable(true)
    );

    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);

    // gameTime em que comeu guano pela última vez (0 = nunca): a recarga do item (GuanoEating) é do vanilla e some ao
    // sair do jogo ou morrer, então ela volta a partir daqui. Mantido ao morrer.
    public static final Supplier<AttachmentType<Long>> GUANO_EATEN = ATTACHMENTS.register(
            "guano_eaten",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, eaten -> eaten != 0L).copyOnDeath().build()
    );

    // Mesma comida da maçã dourada encantada. Os efeitos ficam no power, para só quem o tem recebê-los.
    // Ela não fica no item: o guano só vira comida enquanto quem tem o Banquete o come (ver GuanoEating), então para
    // os outros ele continua sendo o guano normal do Alex's Caves, sem nada de comida (nem no AppleSkin).
    public static final FoodProperties GUANO_FOOD = new FoodProperties.Builder()
            .nutrition(4)
            .saturationModifier(1.2f)
            .alwaysEdible()
            .build();

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        ATTACHMENTS.register(modBus);
        modBus.addListener(GuanoRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, GUANO_EATER);
    }
}
