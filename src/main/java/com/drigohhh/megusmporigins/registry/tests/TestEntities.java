package com.drigohhh.megusmporigins.registry.tests;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.tests.BloodCircleEntity;
import com.drigohhh.megusmporigins.entity.tests.BloodSphereEntity;
import com.drigohhh.megusmporigins.entity.tests.PlasmaBiteEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public class TestEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MeguSMPOrigins.MODID);

    public static final Supplier<EntityType<BloodCircleEntity>> BLOOD_CIRCLE = ENTITIES.register(
            "test_blood_circle",
            () -> EntityType.Builder.<BloodCircleEntity>of(BloodCircleEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .clientTrackingRange(8)
                    .updateInterval(2)
                    .build("test_blood_circle")
    );

    public static final Supplier<EntityType<BloodSphereEntity>> BLOOD_SPHERE = ENTITIES.register(
            "test_blood_sphere",
            () -> EntityType.Builder.<BloodSphereEntity>of(BloodSphereEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .fireImmune()
                    .clientTrackingRange(8)
                    .updateInterval(2)
                    .build("test_blood_sphere")
    );

    public static final Supplier<EntityType<PlasmaBiteEntity>> PLASMA_BITE = ENTITIES.register(
            "test_plasma_bite",
            () -> EntityType.Builder.<PlasmaBiteEntity>of(PlasmaBiteEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .fireImmune()
                    .clientTrackingRange(8)
                    .updateInterval(2)
                    .build("test_plasma_bite")
    );

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        NeoForge.EVENT_BUS.addListener(BloodSphereEntity::onIncomingDamage);
        NeoForge.EVENT_BUS.addListener(BloodCircleEntity::onCasterDamaged);
    }
}
