package com.drigohhh.drismp.registry;

import com.drigohhh.drismp.DriSMP;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(BuiltInRegistries.SOUND_EVENT, DriSMP.MODID);

    public static final Supplier<SoundEvent> BLOOD_DRAIN = SOUNDS.register(
        "blood_drain",
         () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "blood_drain"))
    );
}
