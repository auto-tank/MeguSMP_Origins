package com.drigohhh.megusmporigins.registry.maskeman;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// Registros do Maskeman
public class MaskemanRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);

    // Marca da origem: a passiva Abaixo às Máscaras dá +1 com neoorigins:attribute_modifier. Sincronizada, o cliente
    // também sabe.
    public static final DeferredHolder<Attribute, Attribute> MASKEMAN = ATTRIBUTES.register(
            "maskeman",
            () -> new RangedAttribute("attribute.megusmp_origins.maskeman", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // A máscara no rosto (ver Masks): 0 = nenhuma (o modo base), 1 = Covarde. O valor base é a máscara: fica salvo com o
    // jogador e chega a todos os clientes pela sincronização de atributos.
    public static final DeferredHolder<Attribute, Attribute> MASK = ATTRIBUTES.register(
            "mask",
            () -> new RangedAttribute("attribute.megusmp_origins.mask", 0.0, 0.0, 16.0).setSyncable(true)
    );

    // Quem segura o laço do Covarde (ver Lasso): o id de rede de quem segura + 1, ou 0 para ninguém. Vai em qualquer
    // criatura e chega a todos os clientes por perto pela sincronização de atributos: é assim que eles desenham a corda
    // e que o jogador laçado fica parado.
    public static final DeferredHolder<Attribute, Attribute> LASSOED_BY = ATTRIBUTES.register(
            "lassoed_by",
            () -> new RangedAttribute("attribute.megusmp_origins.lassoed_by", 0.0, 0.0, Integer.MAX_VALUE).setSyncable(true)
    );

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        modBus.addListener(MaskemanRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, MASKEMAN);
        event.add(EntityType.PLAYER, MASK);
        // Qualquer criatura pode ser laçada
        for (EntityType<? extends LivingEntity> type : event.getTypes()) {
            event.add(type, LASSOED_BY);
        }
    }
}
