package com.drigohhh.megusmporigins.oraculo;

import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.ItemAttributeModifiers;

// As quatro armas em que o Caduceus se molda (ver Caduceus), com o dano e a velocidade de ataque de cada uma
public enum CaduceusWeapon {
    SHIELD("caduceus_shield", 5.0, 1.2),
    HATCHET("caduceus_hatchet", 8.0, 1.2),
    RAPIER("caduceus_rapier", 6.0, 2.0),
    SCYTHE("caduceus_scythe", 10.0, 0.9);

    public final String id;
    public final double damage;
    public final double attackSpeed;

    CaduceusWeapon(String id, double damage, double attackSpeed) {
        this.id = id;
        this.damage = damage;
        this.attackSpeed = attackSpeed;
    }

    // Na mão principal (os de um jogador são 1 e 4, por isso as contas)
    public ItemAttributeModifiers attributes() {
        return ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, damage - 1.0,
                        AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, attackSpeed - 4.0,
                        AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .build();
    }
}
