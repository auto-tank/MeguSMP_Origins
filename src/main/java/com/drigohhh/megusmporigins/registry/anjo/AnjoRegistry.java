package com.drigohhh.megusmporigins.registry.anjo;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.anjo.ConstructStatueEntity;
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

// Registros da raça dos Anjos (camada escondida megusmp_origins:race, ver Angels)
public class AnjoRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MeguSMPOrigins.MODID);

    // 1 = é um Anjo (o power Cordeiro de Deus dá o valor com neoorigins:attribute_modifier)
    public static final DeferredHolder<Attribute, Attribute> ANGEL = ATTRIBUTES.register(
            "angel",
            () -> new RangedAttribute("attribute.megusmp_origins.angel", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // 1 = Construto (o power do Evolved da raça): sincronizado, o cliente esconde o corpo dele ao morrer (fica a estátua)
    public static final DeferredHolder<Attribute, Attribute> CONSTRUCT = ATTRIBUTES.register(
            "construct",
            () -> new RangedAttribute("attribute.megusmp_origins.construct", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // A estátua de pedra que o Construto deixa ao morrer: mesmo tamanho de um jogador
    public static final Supplier<EntityType<ConstructStatueEntity>> CONSTRUCT_STATUE = ENTITIES.register(
            "construct_statue",
            () -> EntityType.Builder.<ConstructStatueEntity>of(ConstructStatueEntity::new, MobCategory.MISC)
                    .sized(0.6f, 1.8f)
                    .eyeHeight(1.62f)
                    .clientTrackingRange(10)
                    .build("construct_statue")
    );

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        ENTITIES.register(modBus);
        modBus.addListener(AnjoRegistry::onAttributeModification);
        modBus.addListener(AnjoRegistry::onEntityAttributes);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, ANGEL);
        event.add(EntityType.PLAYER, CONSTRUCT);
    }

    private static void onEntityAttributes(EntityAttributeCreationEvent event) {
        event.put(CONSTRUCT_STATUE.get(), LivingEntity.createLivingAttributes().build());
    }
}
