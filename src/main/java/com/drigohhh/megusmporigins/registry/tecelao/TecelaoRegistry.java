package com.drigohhh.megusmporigins.registry.tecelao;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.tecelao.IllusionCloneEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

// Registros do Tecelão de Ilusões (Projeção de Duplicatas e Presença Escorregadia)
public class TecelaoRegistry {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);

    // A duplicata: mesmo tamanho de um jogador
    public static final Supplier<EntityType<IllusionCloneEntity>> ILLUSION_CLONE = ENTITIES.register(
            "illusion_clone",
            () -> EntityType.Builder.<IllusionCloneEntity>of(IllusionCloneEntity::new, MobCategory.MISC)
                    .sized(0.6f, 1.8f)
                    .eyeHeight(1.62f)
                    .fireImmune()
                    .clientTrackingRange(10)
                    .updateInterval(2)
                    .build("illusion_clone")
    );

    // Marca da Presença Escorregadia: o power em data/megusmp_origins/powers/tecelao dá +1 com neoorigins:attribute_modifier
    public static final DeferredHolder<Attribute, Attribute> SLIPPERY_PRESENCE = ATTRIBUTES.register(
            "slippery_presence",
            () -> new RangedAttribute("attribute.megusmp_origins.slippery_presence", 0.0, 0.0, 1.0).setSyncable(true)
    );

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        ATTRIBUTES.register(modBus);
        modBus.addListener(TecelaoRegistry::onEntityAttributes);
        modBus.addListener(TecelaoRegistry::onAttributeModification);
    }

    private static void onEntityAttributes(EntityAttributeCreationEvent event) {
        event.put(ILLUSION_CLONE.get(), LivingEntity.createLivingAttributes().build());
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, SLIPPERY_PRESENCE);
    }
}
