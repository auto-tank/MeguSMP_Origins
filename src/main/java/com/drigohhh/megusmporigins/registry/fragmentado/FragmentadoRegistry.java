package com.drigohhh.megusmporigins.registry.fragmentado;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// Registros do Fragmentado (a base das classes de fantasma). A skill 1 dele é o Poltergeist, a mesma do Phantom
// Fantasia, com os registros em PhantomFantasiaRegistry.
public class FragmentadoRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);

    // Marca da forma espectral: a passiva Composição Fantasmagórica (das duas origens) dá +1 com
    // neoorigins:attribute_modifier (como a marca do Abysswalker). Por ser sincronizada, todos os clientes sabem quem
    // a tem (para desenhá-lo translúcido).
    public static final DeferredHolder<Attribute, Attribute> FRAGMENTADO = ATTRIBUTES.register(
            "fragmentado",
            () -> new RangedAttribute("attribute.megusmp_origins.fragmentado", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // Marca da passiva Remendo de Alma (só do Fragmentado): o power data/megusmp_origins/powers/fragmentado/remendo_de_alma.json
    // dá +1. Só o servidor usa (SoulMend).
    public static final DeferredHolder<Attribute, Attribute> SOUL_MEND = ATTRIBUTES.register(
            "soul_mend",
            () -> new RangedAttribute("attribute.megusmp_origins.soul_mend", 0.0, 0.0, 1.0)
    );

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        modBus.addListener(FragmentadoRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, FRAGMENTADO);
        event.add(EntityType.PLAYER, SOUL_MEND);
    }
}
