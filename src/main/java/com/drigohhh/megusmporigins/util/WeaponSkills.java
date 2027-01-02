package com.drigohhh.megusmporigins.util;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentTarget;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

import javax.annotation.Nullable;

// As habilidades feitas com a arma inata da origem (o arremesso da Ignidraco e os do Non-ending Arsenal, o Judgement Cut,
// o Great Split, o Ouroboros, a Lua Crescente, o Erasing e o dash do Escudo do Caduceus) herdam os encantamentos dela:
// - damage: os de dano (Afiação, Julgamento, Ruína dos Artrópodes e os de outros mods), como num golpe carregado;
// - afterHit: a Repulsão e os que agem em quem foi atingido (Aspecto Flamejante, a lentidão da Ruína dos Artrópodes...);
// - hurtWithThrown: o Saque, que sozinho não valeria com a arma fora da mão.
// O vanilla só aplica vários deles num golpe direto (o Aspecto Flamejante nunca pega num arremesso), por isso aqui os
// encantamentos veem sempre um golpe corpo a corpo do dono (blow). O dano em si continua saindo com o tipo de dano da
// habilidade, com as regras dela (armadura, tetos, mensagens de morte).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class WeaponSkills {
    // O alvo de uma arma arremessada, enquanto ele leva o dano
    private static final class Throw {
        final ServerPlayer owner;
        final ItemStack weapon;
        final Entity target;
        // O que estava na mão do dono (null enquanto a arma não está nela) e em que espaço
        @Nullable
        ItemStack held;
        int slot;

        Throw(ServerPlayer owner, ItemStack weapon, Entity target) {
            this.owner = owner;
            this.weapon = weapon.copy();
            this.target = target;
        }
    }

    // Só no servidor, e só durante o hurt
    @Nullable
    private static Throw current;

    private WeaponSkills() {}

    private static DamageSource blow(ServerPlayer attacker) {
        return attacker.damageSources().playerAttack(attacker);
    }

    // O dano da habilidade neste alvo, com os encantamentos de dano da arma
    public static float damage(ServerPlayer attacker, ItemStack weapon, Entity target, float base) {
        return EnchantmentHelper.modifyDamage(attacker.serverLevel(), weapon, target, blow(attacker), base);
    }

    // Depois de o dano entrar. direction: para onde o golpe empurra (só a Repulsão da arma; sem ela, nada é empurrado)
    public static void afterHit(ServerPlayer attacker, ItemStack weapon, Entity target, Vec3 direction) {
        ServerLevel level = attacker.serverLevel();
        DamageSource blow = blow(attacker);
        float knockback = EnchantmentHelper.modifyKnockback(level, weapon, target, blow, 0.0f);
        Vec3 flat = new Vec3(direction.x, 0.0, direction.z);
        if (knockback > 0.0f && target instanceof LivingEntity living && flat.lengthSqr() > 1.0E-4) {
            flat = flat.normalize();
            living.knockback(knockback * 0.5, -flat.x, -flat.z);
            living.hurtMarked = true;
        }
        EnchantmentHelper.runIterationOnItem(weapon, EquipmentSlot.MAINHAND, attacker, (enchantment, enchantmentLevel, item) ->
                enchantment.value().doPostAttack(level, enchantmentLevel, item, EnchantmentTarget.ATTACKER, target, blow));
    }

    // ===== O Saque da arma arremessada =====

    // O jogo sorteia os drops olhando a mão de quem matou, e a arma arremessada já saiu dela. Se este dano matar o alvo, a
    // mão do dono fica com a arma só enquanto ele morre (onDeath), e volta ao que era antes de sair daqui
    public static boolean hurtWithThrown(ServerPlayer owner, ItemStack weapon, Entity target, DamageSource source, float amount) {
        if (!weapon.isEnchanted() || target instanceof Player) {
            return target.hurt(source, amount);
        }
        Throw before = current;
        Throw now = new Throw(owner, weapon, target);
        current = now;
        try {
            return target.hurt(source, amount);
        } finally {
            current = before;
            giveHandBack(now);
        }
    }

    // LOWEST: só se ninguém impediu a morte; os drops vêm logo depois
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        Throw now = current;
        if (now == null || event.getEntity() != now.target || now.held != null || !now.owner.isAlive()) {
            return;
        }
        Inventory inventory = now.owner.getInventory();
        now.slot = inventory.selected;
        now.held = inventory.items.get(now.slot);
        inventory.items.set(now.slot, now.weapon);
    }

    private static void giveHandBack(Throw now) {
        if (now.held == null) {
            return;
        }
        Inventory inventory = now.owner.getInventory();
        if (inventory.items.get(now.slot) == now.weapon) {
            inventory.items.set(now.slot, now.held);
        } else if (!now.held.isEmpty()) {
            // O dono morreu no mesmo instante e o inventário dele já caiu: o item vai junto
            now.owner.drop(now.held, true, false);
        }
    }
}
