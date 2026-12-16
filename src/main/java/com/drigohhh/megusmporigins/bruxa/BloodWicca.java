package com.drigohhh.megusmporigins.bruxa;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

// Wicca Sanguinária (passiva da Bruxa Coração): todo golpe de arma da bruxa a cura em 15% do dano final que causou
// (depois da armadura, encantamentos e efeitos; o que os corações de absorção do alvo seguraram também conta).
// - Arma corpo a corpo: o golpe dela com um item que tem dano de ataque (espadas, machados, lanças, tridente na mão,
//   maça e armas de outros mods), incluindo o golpe de varredura. Soco não conta.
// - Arma à distância: qualquer projétil dela (flechas, tridente arremessado, fogos da besta...).
// - Não contam os danos que vêm depois do golpe (veneno, fogo, sangramento etc.): esses não vêm dela nem do projétil.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class BloodWicca {
    private static final float LIFESTEAL = 0.15f;

    private BloodWicca() {}

    // LOWEST: o dano final, depois de qualquer outro mod mexer
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent.Post event) {
        DamageSource source = event.getSource();
        if (!(source.getEntity() instanceof ServerPlayer witch) || event.getEntity() == witch
                || !BruxaCoracao.isWitch(witch) || witch.isDeadOrDying()) {
            return;
        }
        Entity direct = source.getDirectEntity();
        boolean weaponHit = direct == witch ? isWeapon(witch.getMainHandItem())
                : direct instanceof Projectile projectile && projectile.getOwner() == witch;
        if (!weaponHit) {
            return;
        }
        float dealt = event.getNewDamage() + event.getReduction(DamageContainer.Reduction.ABSORPTION);
        if (dealt > 0.0f) {
            witch.heal(dealt * LIFESTEAL);
        }
    }

    private static boolean isWeapon(ItemStack stack) {
        return !stack.isEmpty() && stack.getAttributeModifiers().modifiers().stream()
                .anyMatch(entry -> entry.attribute().value() == Attributes.ATTACK_DAMAGE.value() && entry.modifier().amount() > 0.0);
    }
}
