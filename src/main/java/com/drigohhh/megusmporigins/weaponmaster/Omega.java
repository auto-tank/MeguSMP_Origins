package com.drigohhh.megusmporigins.weaponmaster;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.darkslayer.DarkSlayer;
import com.drigohhh.megusmporigins.item.weaponmaster.OmegaItem;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.weaponmaster.WeaponMasterRegistry;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import com.drigohhh.megusmporigins.util.Soulbound;
import com.drigohhh.megusmporigins.util.Sweep;
import com.drigohhh.megusmporigins.util.WeaponStash;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DecoratedPotBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingSwapItemsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.Map;
import java.util.UUID;

// Ômega, a maça do ódio: a arma da forma do Magnum Opus: Rendezvous (Rendezvous), feita dos cacos das cinco do Arsenal.
// - Fica num espaço da hotbar só dela (o que estava na mão quando a forma começou) pelo minuto inteiro: ele pode trocar de
//   espaço e voltar. O item que estava ali fica num attachment (OMEGA_STASH) e volta no fim. Com um baú ou outro menu
//   aberto ela some, e volta quando ele fecha.
// - Ao acertar (golpe corpo a corpo, aliados não contam): Veneno II (Viperidae), Lentidão e Wither (Obscura) por 3s e 2s de
//   fogo (Igna, dois pulsos de dano) no alvo; Velocidade II (Arashi), Regeneração II e 2 corações de absorção (Nereid) por
//   2s nele.
// - Golpe com a recarga (quase) cheia conta para o Vaultbreaker; o apressado, não.
// - Quem só foi pego pelo golpe em área leva o dano da varredura e mais nada, e não conta para o Vaultbreaker.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Omega {
    private static final int DEBUFF_TICKS = 3 * 20;
    private static final float FIRE_SECONDS = 2.0f;
    private static final int BUFF_TICKS = 2 * 20;
    private static final float FULL_CHARGE = 0.8f;

    private static final class Hold {
        final int slot;
        boolean out;

        Hold(int slot) {
            this.slot = slot;
        }
    }

    // Só no servidor: o espaço da hotbar da Ômega de cada um, e se ela está nele agora
    private static final Map<UUID, Hold> HOLDS = PlayerMemory.untilServerStops();

    private Omega() {}

    public static boolean isHeld(Player player) {
        return player.getMainHandItem().getItem() instanceof OmegaItem;
    }

    public static boolean isValidHere(ServerPlayer player, ItemStack stack, int slot) {
        Hold hold = HOLDS.get(player.getUUID());
        return hold != null && hold.out && hold.slot == slot && player.getInventory().items.get(slot) == stack;
    }

    // A força do golpe pela recarga de ataque, na conta do vanilla (um clique apressado leva só uma parte)
    static float chargeFactor(Player player) {
        float charge = player.getAttackStrengthScale(0.5f);
        return 0.2f + charge * charge * 0.8f;
    }

    // ===== O espaço dela =====

    static void draw(ServerPlayer player) {
        WeaponStash.giveBack(player, WeaponMasterRegistry.OMEGA_STASH, -1);
        Hold hold = new Hold(player.getInventory().selected);
        HOLDS.put(player.getUUID(), hold);
        place(player, hold);
    }

    private static void place(ServerPlayer player, Hold hold) {
        Inventory inventory = player.getInventory();
        player.setData(WeaponMasterRegistry.OMEGA_STASH, inventory.getItem(hold.slot));
        inventory.setItem(hold.slot, new ItemStack(WeaponMasterRegistry.OMEGA.get()));
        hold.out = true;
    }

    private static void takeAway(ServerPlayer player, Hold hold) {
        hold.out = false;
        Soulbound.removeAll(player, stack -> stack.getItem() instanceof OmegaItem);
        WeaponStash.giveBack(player, WeaponMasterRegistry.OMEGA_STASH, hold.slot);
    }

    static void remove(ServerPlayer player) {
        Hold hold = HOLDS.remove(player.getUUID());
        if (hold != null && hold.out) {
            takeAway(player, hold);
        }
    }

    // A cada tick da forma: ela sempre no espaço dela (trocada com as teclas de número, jogada...), fora de qualquer menu
    static void keep(ServerPlayer player) {
        Hold hold = HOLDS.get(player.getUUID());
        if (hold == null) {
            return;
        }
        boolean menu = player.containerMenu != player.inventoryMenu;
        if (menu || !hold.out) {
            if (menu && hold.out) {
                takeAway(player, hold);
            } else if (!menu) {
                place(player, hold);
            }
            return;
        }
        Inventory inventory = player.getInventory();
        ItemStack there = inventory.getItem(hold.slot);
        if (there.getItem() instanceof OmegaItem) {
            return;
        }
        // O que tomou o lugar dela vai para onde ela foi parar, ou para onde couber
        int moved = -1;
        for (int i = 0; i < inventory.items.size(); i++) {
            if (inventory.items.get(i).getItem() instanceof OmegaItem) {
                moved = i;
                break;
            }
        }
        Soulbound.removeAll(player, stack -> stack.getItem() instanceof OmegaItem);
        inventory.setItem(hold.slot, new ItemStack(WeaponMasterRegistry.OMEGA.get()));
        if (!there.isEmpty()) {
            if (moved >= 0) {
                inventory.setItem(moved, there);
            } else {
                inventory.placeItemBackInInventory(there);
            }
        }
    }

    // Passa a mão para ela (o Irreverence and Opposition bate com ela no chão)
    static void select(ServerPlayer player) {
        Hold hold = HOLDS.get(player.getUUID());
        if (hold != null && hold.out && player.getInventory().selected != hold.slot) {
            player.getInventory().selected = hold.slot;
            player.connection.send(new ClientboundSetCarriedItemPacket(hold.slot));
        }
    }

    // ===== Ao acertar =====

    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        DamageSource source = event.getSource();
        if (!source.is(DamageTypes.PLAYER_ATTACK) || !(source.getDirectEntity() instanceof ServerPlayer player)
                || !isHeld(player) || !Rendezvous.hasRisen(player) || event.getEntity() == player
                || event.getNewDamage() + event.getReduction(DamageContainer.Reduction.ABSORPTION) <= 0
                || Sweep.isSwept(player, event.getEntity(), source) || MediadorAllies.isAlly(player, event.getEntity())) {
            return;
        }
        LivingEntity target = event.getEntity();
        target.addEffect(new MobEffectInstance(MobEffects.POISON, DEBUFF_TICKS, 1), player);
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, DEBUFF_TICKS, 0), player);
        target.addEffect(new MobEffectInstance(MobEffects.WITHER, DEBUFF_TICKS, 0), player);
        target.igniteForSeconds(FIRE_SECONDS);
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, BUFF_TICKS, 1));
        player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, BUFF_TICKS, 1));
        player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, BUFF_TICKS, 0));
        boolean heavy = player.getAttackStrengthScale(0.5f) >= FULL_CHARGE;
        if (heavy) {
            Vaultbreaker.hit(player);
        }
        hitEffects(player, target, heavy);
    }

    private static void hitEffects(ServerPlayer player, LivingEntity target, boolean heavy) {
        ServerLevel level = player.serverLevel();
        Vec3 at = target.getBoundingBox().getCenter();
        ParticleBatch batch = new ParticleBatch(level);
        batch.add(Rendezvous.CYAN, at.x, at.y, at.z, heavy ? 14 : 5, 0.35, 0.45, 0.35, 0.0);
        batch.add(Rendezvous.PURPLE, at.x, at.y, at.z, heavy ? 10 : 3, 0.35, 0.45, 0.35, 0.0);
        if (heavy) {
            batch.add(ParticleTypes.ENCHANTED_HIT, at.x, at.y, at.z, 12, 0.2, 0.3, 0.2, 0.4);
        }
        batch.send();
        if (heavy) {
            DarkSlayer.sound(level, at, SoundEvents.MACE_SMASH_AIR, 0.9f, 0.8f + 0.1f * Mth.clamp(Vaultbreaker.hits(player), 0, 5));
        }
    }

    // ===== O que mexeria nela =====

    // Suporte de armadura, moldura e allay a tirariam da mão
    @SubscribeEvent
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.getItemStack().getItem() instanceof OmegaItem && Soulbound.takesItems(event.getTarget())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getItemStack().getItem() instanceof OmegaItem && Soulbound.takesItems(event.getTarget())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getItemStack().getItem() instanceof OmegaItem
                && event.getLevel().getBlockState(event.getPos()).getBlock() instanceof DecoratedPotBlock) {
            event.setUseBlock(TriState.FALSE);
        }
    }

    @SubscribeEvent
    public static void onSwapHands(LivingSwapItemsEvent.Hands event) {
        if (event.getEntity() instanceof ServerPlayer player && isHeld(player)) {
            event.setCanceled(true);
        }
    }

    // A forma já a tirou na morte (Rendezvous.onDeath): isto é só a garantia
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDrops(LivingDropsEvent event) {
        event.getDrops().removeIf(drop -> drop.getItem().getItem() instanceof OmegaItem);
    }

    // O servidor pode ter caído no meio da forma
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Soulbound.removeAll(player, stack -> stack.getItem() instanceof OmegaItem);
            WeaponStash.giveBack(player, WeaponMasterRegistry.OMEGA_STASH, -1);
        }
    }
}
