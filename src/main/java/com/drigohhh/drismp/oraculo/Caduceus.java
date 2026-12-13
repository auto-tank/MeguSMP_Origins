package com.drigohhh.drismp.oraculo;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.item.oraculo.CaduceusPiece;
import com.drigohhh.drismp.registry.oraculo.OraculoRegistry;
import com.drigohhh.drismp.skillclock.SkillClock;
import com.drigohhh.drismp.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import com.drigohhh.drismp.util.Soulbound;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Vector3f;

// Caduceus / Arsenal (skill 2 do Oráculo do Indicador; o poder do NeoOrigins só roda /drismp_caduceus): o cabo dourado
// (CaduceusItem) que molda o metal líquido em armas (CaduceusWeapon).
// - O Oráculo sempre tem um, e só um: entra no inventário ao escolher a origem (e volta se sumir), não pode ser largado
//   (caído no chão some e volta como Caduceus) nem guardado em baús ou outros menus (volta para o inventário na hora). Com
//   quem não é Oráculo, ele some (CaduceusPiece).
// - A tecla molda o Caduceus (ou a arma atual) numa arma aleatória, diferente da atual, no mesmo espaço do inventário onde
//   ele está. Recarga de 5s entre trocas.
// - A arma volta a ser o Caduceus depois de 1 minuto sem causar dano; trocar de arma reinicia o minuto. O relógio acima
//   da fome mostra esse minuto com a arma moldada e a recarga da troca com o Caduceus (SkillClock.CADUCEUS).
// - Morrer: não cai nada (keepInventory ou não); o jogador renasce com o Caduceus na forma neutra.
// Os stacks e os efeitos dos golpes das armas ficam na Execução (Execution).
@EventBusSubscriber(modid = DriSMP.MODID)
public final class Caduceus {
    private static final int SWAP_COOLDOWN_TICKS = 5 * 20;
    private static final int IDLE_TICKS = 60 * 20;
    // De quanto em quanto tempo confere se ele tem um (e só um) Caduceus
    private static final int KEEP_INTERVAL = 10;

    // O metal líquido escuro e o dourado do cabo
    private static final DustParticleOptions DARK_METAL = new DustParticleOptions(new Vector3f(0.12f, 0.1f, 0.16f), 1.2f);
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(1.0f, 0.78f, 0.2f), 1.0f);

    private Caduceus() {}

    public static Item itemOf(CaduceusWeapon weapon) {
        return switch (weapon) {
            case SHIELD -> OraculoRegistry.CADUCEUS_SHIELD.get();
            case HATCHET -> OraculoRegistry.CADUCEUS_HATCHET.get();
            case RAPIER -> OraculoRegistry.CADUCEUS_RAPIER.get();
            case SCYTHE -> OraculoRegistry.CADUCEUS_SCYTHE.get();
        };
    }

    // ===== A tecla =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("drismp_caduceus")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void use(ServerPlayer player) {
        if (!Shin.isOraculo(player) || !SkillClocks.freshPress(player, SkillClock.CADUCEUS) || player.isSpectator()
                || player.isDeadOrDying()) {
            return;
        }
        if (SkillClocks.refuseIfCooling(player, player.getData(OraculoRegistry.CADUCEUS_SWAP_USED), SWAP_COOLDOWN_TICKS,
                "Caduceus")) {
            return;
        }
        int slot = findSlot(player.getInventory());
        if (slot < 0) {
            player.displayClientMessage(Component.literal("O Caduceus precisa estar no seu inventário")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        CaduceusWeapon current = CaduceusPiece.weaponOf(player.getInventory().getItem(slot));
        CaduceusWeapon[] all = CaduceusWeapon.values();
        CaduceusWeapon next;
        do {
            next = all[player.getRandom().nextInt(all.length)];
        } while (next == current);
        long now = player.level().getGameTime();
        player.setData(OraculoRegistry.CADUCEUS_SWAP_USED, now);
        player.setData(OraculoRegistry.CADUCEUS_LAST_USE, now);
        replace(player, slot, new ItemStack(itemOf(next)));
        moldEffects(player);
    }

    // O primeiro espaço do inventário (hotbar, mochila, armadura e segunda mão) com o Caduceus ou uma arma dele
    private static int findSlot(Inventory inventory) {
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (CaduceusPiece.is(inventory.getItem(i))) {
                return i;
            }
        }
        return -1;
    }

    // Troca o que está no espaço (parando de bloquear, se era o escudo em uso)
    private static void replace(ServerPlayer player, int slot, ItemStack stack) {
        ItemStack old = player.getInventory().getItem(slot);
        if (player.isUsingItem() && player.getUseItem() == old) {
            player.stopUsingItem();
        }
        player.getInventory().setItem(slot, stack);
    }

    private static void moldEffects(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        double y = player.getY() + player.getBbHeight() * 0.55;
        level.sendParticles(DARK_METAL, player.getX(), y, player.getZ(), 16, 0.3, 0.3, 0.3, 0.0);
        level.sendParticles(GOLD, player.getX(), y, player.getZ(), 6, 0.3, 0.3, 0.3, 0.0);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_NETHERITE,
                SoundSource.PLAYERS, 1.0f, 0.8f);
    }

    // ===== O tick: sempre um Caduceus, a volta à forma neutra e o relógio =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean oraculo = Shin.isOraculo(player);
        if (oraculo) {
            // O relógio do mundo pode ter voltado: a troca e o último uso da arma nunca ficam no futuro
            SkillClocks.clampStoredTime(player, OraculoRegistry.CADUCEUS_SWAP_USED, 0);
            SkillClocks.clampStoredTime(player, OraculoRegistry.CADUCEUS_LAST_USE, 0);
            Soulbound.pullBackFromMenus(player, CaduceusPiece::is);
            if (player.tickCount % KEEP_INTERVAL == 0) {
                Soulbound.keepOne(player, CaduceusPiece::is, () -> new ItemStack(OraculoRegistry.CADUCEUS.get()));
            }
            revertIfIdle(player);
        }
        long lastUse = player.getData(OraculoRegistry.CADUCEUS_LAST_USE);
        long swapUsed = player.getData(OraculoRegistry.CADUCEUS_SWAP_USED);
        boolean armed = oraculo && hasWeapon(player.getInventory());
        SkillClocks.sync(player, SkillClock.CADUCEUS, oraculo, armed ? lastUse + IDLE_TICKS : 0L, IDLE_TICKS, 0L, 0,
                swapUsed == 0L ? 0L : swapUsed + SWAP_COOLDOWN_TICKS, SWAP_COOLDOWN_TICKS);
    }

    private static boolean hasWeapon(Inventory inventory) {
        int slot = findSlot(inventory);
        return slot >= 0 && CaduceusPiece.weaponOf(inventory.getItem(slot)) != null;
    }

    // 1 minuto sem a arma causar dano: volta a ser o Caduceus
    private static void revertIfIdle(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        int slot = findSlot(inventory);
        if (slot < 0 || CaduceusPiece.weaponOf(inventory.getItem(slot)) == null) {
            return;
        }
        if (player.level().getGameTime() - player.getData(OraculoRegistry.CADUCEUS_LAST_USE) >= IDLE_TICKS) {
            replace(player, slot, new ItemStack(OraculoRegistry.CADUCEUS.get()));
            moldEffects(player);
        }
    }

    // ===== O dano da arma (o minuto recomeça) =====

    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        Entity attacker = event.getSource().getEntity();
        if (event.getNewDamage() > 0 && attacker instanceof ServerPlayer player
                && event.getSource().getDirectEntity() == player && Shin.isOraculo(player)
                && CaduceusPiece.weaponOf(player.getMainHandItem()) != null) {
            player.setData(OraculoRegistry.CADUCEUS_LAST_USE, player.level().getGameTime());
        }
    }

    // ===== Morte =====

    // Não cai nada: o jogador renasce com um Caduceus (keepOne)
    @SubscribeEvent
    public static void onDrops(LivingDropsEvent event) {
        if (event.getEntity() instanceof ServerPlayer) {
            event.getDrops().removeIf(drop -> CaduceusPiece.is(drop.getItem()));
        }
    }

    // Com keepInventory a arma passa para o jogador que renasce: volta a ser o Caduceus
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (!event.isWasDeath() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (CaduceusPiece.weaponOf(inventory.getItem(i)) != null) {
                inventory.setItem(i, new ItemStack(OraculoRegistry.CADUCEUS.get()));
            }
        }
    }
}
