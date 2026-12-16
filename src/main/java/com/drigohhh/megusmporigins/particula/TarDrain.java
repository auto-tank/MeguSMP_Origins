package com.drigohhh.megusmporigins.particula;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.item.particula.AlcatraoItem;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.registry.particula.ParticulaRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Tiers;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// O Senhor da Praia dos Mortos (o poder do NeoOrigins só roda /megusmp_origins_alcatrao): a arma da mão (qualquer item com dano
// de ataque, como no Emissário do Piche) vira um Alcatrão (AlcatraoItem), que se come como uma maçã dourada.
// - Gasta 50% da durabilidade máxima da arma; com menos que isso sobrando, ela se desfaz (e o Alcatrão sai igual).
// - Numa arma com piche (TarWeapons), não gasta durabilidade, mas o piche sai na hora.
// - O Alcatrão seca depressa: 1 segundo a cada 65,5 de durabilidade gasta (metade de uma espada de pedra), no mínimo
//   1s; a arma com piche conta como se tivesse gastado os 50%. Ex.: espada de ferro 1,9s, de diamante 11,9s. Arma sem
//   durabilidade (só com piche): 6s.
// - Ele vai para a mão (no lugar da arma, se ela se desfez), para a outra mão, para o inventário ou, sem espaço, para o
//   chão. Recarga de 20s.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class TarDrain {
    private static final int COOLDOWN_TICKS = 20 * 20;
    private static final double DRAIN_FRACTION = 0.5;
    // A durabilidade que vale 1 segundo de Alcatrão: metade da espada de pedra
    private static final double DURABILITY_PER_SECOND = Tiers.STONE.getUses() / 2.0;
    private static final int MIN_LIFETIME_TICKS = 20;
    private static final int NO_DURABILITY_LIFETIME_TICKS = 6 * 20;

    // Só no servidor: a contagem de apertos no último uso (segurar a tecla não repete)
    private static final Map<UUID, Integer> LAST_PRESS = new HashMap<>();

    private TarDrain() {}

    // O relógio acima da fome: só os 20s de recarga, em cinza, desde o uso
    @SubscribeEvent
    public static void onClockTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean particula = TarStock.isParticula(player);
        long end = 0L;
        if (particula) {
            // O relógio do mundo pode ter voltado: o fim da recarga nunca passa de 20s à frente
            SkillClocks.clampStoredTime(player, ParticulaRegistry.ALCATRAO_COOLDOWN_END, COOLDOWN_TICKS);
            end = player.getData(ParticulaRegistry.ALCATRAO_COOLDOWN_END);
        }
        SkillClocks.sync(player, SkillClock.ALCATRAO, particula, 0L, 0, 0L, 0, end, COOLDOWN_TICKS);
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_alcatrao")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static boolean freshPress(ServerPlayer player) {
        int presses = SkillKeyPayload.presses(player);
        Integer last = LAST_PRESS.put(player.getUUID(), presses);
        return last == null || presses > last;
    }

    private static void use(ServerPlayer player) {
        if (!TarStock.isParticula(player) || !freshPress(player)) {
            return;
        }
        long now = player.level().getGameTime();
        long remaining = player.getData(ParticulaRegistry.ALCATRAO_COOLDOWN_END) - now;
        if (remaining > 0) {
            player.displayClientMessage(Component.literal("O Senhor da Praia dos Mortos em recarga (" + (remaining + 19) / 20 + "s)"), true);
            return;
        }
        ItemStack weapon = player.getMainHandItem();
        if (!TarWeapons.canCoat(weapon)) {
            player.displayClientMessage(Component.literal("Segure uma arma para transformá-la em Alcatrão"), true);
            return;
        }
        TarCoat coat = TarWeapons.activeCoat(weapon, now);
        if (coat == null && !weapon.isDamageableItem()) {
            player.displayClientMessage(Component.literal("Esta arma não tem durabilidade para virar Alcatrão"), true);
            return;
        }

        double drained;
        boolean broke = false;
        if (coat != null) {
            // O piche vira o Alcatrão: a arma fica inteira, mas perde o piche
            weapon.remove(ParticulaRegistry.TAR_COAT.get());
            drained = weapon.getMaxDamage() * DRAIN_FRACTION;
        } else {
            int cost = (int) Math.ceil(weapon.getMaxDamage() * DRAIN_FRACTION);
            int left = weapon.getMaxDamage() - weapon.getDamageValue();
            if (left <= cost) {
                drained = left;
                broke = true;
            } else {
                weapon.setDamageValue(weapon.getDamageValue() + cost);
                drained = cost;
            }
        }

        // Arma sem durabilidade (só chega aqui com piche): tempo fixo
        int lifetime = weapon.isDamageableItem() || broke
                ? Math.max(MIN_LIFETIME_TICKS, (int) Math.round(drained / DURABILITY_PER_SECOND * 20))
                : NO_DURABILITY_LIFETIME_TICKS;
        ItemStack alcatrao = AlcatraoItem.create(player, now + lifetime, lifetime);
        if (broke) {
            ItemStack broken = weapon.copy();
            weapon.shrink(1);
            EventHooks.onPlayerDestroyItem(player, broken, InteractionHand.MAIN_HAND);
            player.onEquippedItemBroken(broken.getItem(), EquipmentSlot.MAINHAND);
        }
        give(player, alcatrao);
        player.setData(ParticulaRegistry.ALCATRAO_COOLDOWN_END, now + COOLDOWN_TICKS);

        ServerLevel level = player.serverLevel();
        level.sendParticles(ParticleTypes.SQUID_INK, player.getX(), player.getY() + 1.0, player.getZ(), 12, 0.3, 0.3, 0.3, 0.02);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.HONEY_DRINK, SoundSource.PLAYERS, 1.0f, 0.5f);
        player.displayClientMessage(Component.literal(String.format(java.util.Locale.forLanguageTag("pt-BR"),
                "Alcatrão: seca em %.1fs", lifetime / 20.0)).withStyle(ChatFormatting.DARK_GRAY), true);
    }

    // Na mão (onde estava a arma, se ela se desfez), na outra mão, no inventário ou, sem espaço, no chão
    private static void give(ServerPlayer player, ItemStack alcatrao) {
        if (player.getMainHandItem().isEmpty()) {
            player.setItemInHand(InteractionHand.MAIN_HAND, alcatrao);
        } else if (player.getOffhandItem().isEmpty()) {
            player.setItemInHand(InteractionHand.OFF_HAND, alcatrao);
        } else if (!player.getInventory().add(alcatrao)) {
            player.drop(alcatrao, false);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_PRESS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        LAST_PRESS.clear();
    }
}
