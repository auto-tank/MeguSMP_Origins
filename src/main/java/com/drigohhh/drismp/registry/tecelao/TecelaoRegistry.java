package com.drigohhh.drismp.registry.tecelao;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.entity.tecelao.IllusionCloneEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

// Registros do Tecelão de Ilusões (Projeção de Duplicatas)
public class TecelaoRegistry {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, DriSMP.MODID);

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

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        modBus.addListener(TecelaoRegistry::onEntityAttributes);
    }

    private static void onEntityAttributes(EntityAttributeCreationEvent event) {
        event.put(ILLUSION_CLONE.get(), LivingEntity.createLivingAttributes().build());
    }
}
