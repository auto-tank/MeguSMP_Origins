package com.drigohhh.megusmporigins.util;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

// Modificadores de atributo temporários (não salvos), usados por quase todas as skills. Só mexem no atributo quando o
// valor muda de verdade: o vanilla trata qualquer modificador novo como mudança, mesmo com o mesmo valor, e reenvia o
// atributo ao cliente. Quem chama a cada tick mandava um pacote por tick à toa.
public final class Modifiers {
    private Modifiers() {}

    public static void set(LivingEntity entity, Holder<Attribute> attribute, ResourceLocation id, double amount,
                           AttributeModifier.Operation operation) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier current = instance.getModifier(id);
        if (current == null || current.amount() != amount || current.operation() != operation) {
            instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, operation));
        }
    }

    // Com 0 o modificador sai
    public static void setOrRemove(LivingEntity entity, Holder<Attribute> attribute, ResourceLocation id, double amount,
                                   AttributeModifier.Operation operation) {
        if (amount == 0) {
            remove(entity, attribute, id);
        } else {
            set(entity, attribute, id, amount, operation);
        }
    }

    public static void remove(LivingEntity entity, Holder<Attribute> attribute, ResourceLocation id) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance != null) {
            instance.removeModifier(id);
        }
    }
}
