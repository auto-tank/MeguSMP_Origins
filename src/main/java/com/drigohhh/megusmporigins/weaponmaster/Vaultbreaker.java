package com.drigohhh.megusmporigins.weaponmaster;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.darkslayer.DarkSlayer;
import com.drigohhh.megusmporigins.registry.weaponmaster.WeaponMasterRegistry;
import com.drigohhh.megusmporigins.util.Modifiers;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.CriticalHitEvent;

// Magnum Opus: Vaultbreaker, a passiva que toma o lugar do Non-ending Arsenal na forma do Magnum Opus: Rendezvous
// (Rendezvous). Cada golpe carregado da Ômega (Omega) dá um passo, que é a cor da barra da forma (VaultbreakerHud), e os
// bônus se somam:
// - 2 golpes, roxa: +20% de velocidade de ataque;
// - 3 golpes, amarela: +3 de dano;
// - 4 golpes, laranja: mais 20% de velocidade de ataque;
// - 5 golpes, vermelha: +50% no multiplicador do crítico (1,5x vira 2x).
// Os golpes não se perdem até o fim da forma (o tamanho da barra é o tempo dela). Os bônus só valem com a Ômega na mão.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Vaultbreaker {
    public static final int MAX_HITS = 5;
    private static final int PURPLE = 2;
    private static final int YELLOW = 3;
    private static final int ORANGE = 4;
    private static final int RED = 5;
    private static final double ATTACK_SPEED = 0.2;
    private static final double DAMAGE = 3.0;
    private static final float CRITICAL = 0.5f;

    private static final ResourceLocation HITS_ID = MeguSMPOrigins.id("vaultbreaker_hits");
    private static final ResourceLocation SPEED_ID = MeguSMPOrigins.id("vaultbreaker_attack_speed");
    private static final ResourceLocation DAMAGE_ID = MeguSMPOrigins.id("vaultbreaker_damage");

    private Vaultbreaker() {}

    // Vale nos dois lados: o atributo é sincronizado
    public static int hits(Player player) {
        return player.getAttributes().hasAttribute(WeaponMasterRegistry.VAULTBREAKER)
                ? (int) Math.round(player.getAttributeValue(WeaponMasterRegistry.VAULTBREAKER)) : 0;
    }

    static void hit(ServerPlayer player) {
        int hits = hits(player);
        if (hits >= MAX_HITS) {
            return;
        }
        set(player, hits + 1);
        if (hits + 1 >= PURPLE) {
            DarkSlayer.sound(player.serverLevel(), player.position(), SoundEvents.VAULT_INSERT_ITEM, 1.5f, 0.6f + 0.15f * (hits + 1));
        }
        if (hits + 1 == RED) {
            DarkSlayer.sound(player.serverLevel(), player.position(), SoundEvents.VAULT_OPEN_SHUTTER, 1.5f, 0.6f);
            player.displayClientMessage(Component.literal("Vaultbreaker no máximo").withStyle(ChatFormatting.RED), true);
        }
    }

    static void set(ServerPlayer player, int hits) {
        Modifiers.setOrRemove(player, WeaponMasterRegistry.VAULTBREAKER, HITS_ID, hits, AttributeModifier.Operation.ADD_VALUE);
    }

    static void tick(ServerPlayer player) {
        int hits = Omega.isHeld(player) ? hits(player) : 0;
        double speed = (hits >= PURPLE ? ATTACK_SPEED : 0.0) + (hits >= ORANGE ? ATTACK_SPEED : 0.0);
        Modifiers.setOrRemove(player, Attributes.ATTACK_SPEED, SPEED_ID, speed, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        Modifiers.setOrRemove(player, Attributes.ATTACK_DAMAGE, DAMAGE_ID, hits >= YELLOW ? DAMAGE : 0.0,
                AttributeModifier.Operation.ADD_VALUE);
    }

    static void clear(ServerPlayer player) {
        set(player, 0);
        Modifiers.remove(player, Attributes.ATTACK_SPEED, SPEED_ID);
        Modifiers.remove(player, Attributes.ATTACK_DAMAGE, DAMAGE_ID);
    }

    // Roda nos dois lados
    @SubscribeEvent
    public static void onCritical(CriticalHitEvent event) {
        Player player = event.getEntity();
        if (event.isCriticalHit() && hits(player) >= RED && Omega.isHeld(player)) {
            event.setDamageMultiplier(event.getDamageMultiplier() + CRITICAL);
        }
    }
}
