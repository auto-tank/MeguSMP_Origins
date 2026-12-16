package com.drigohhh.megusmporigins.anjo;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.compat.PlayerReviveCompat;
import com.drigohhh.megusmporigins.entity.anjo.ConstructStatueEntity;
import com.drigohhh.megusmporigins.item.oath.DivineAppleItem;
import com.drigohhh.megusmporigins.oath.Oath;
import com.drigohhh.megusmporigins.registry.anjo.AnjoRegistry;
import com.drigohhh.megusmporigins.util.ReviveHealing;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.CandleCakeBlock;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// A raça dos Anjos: a camada escondida megusmp_origins:race do NeoOrigins (como a dos juramentos), com duas origens, dadas pela
// staff com /neoorigins set <jogador> megusmp_origins:race <origem>:
// - megusmp_origins:race_angel (Anjo): só o Cordeiro de Deus;
// - megusmp_origins:race_angel_lore (Anjo de Lore): o Cordeiro de Deus e o Construto.
// Qualquer Anjo jura ao seu Deus em segredo, sem o anúncio no chat (ver Oaths.eat).
//
// Cordeiro de Deus (todos os Anjos; o power dá os 20 corações e a Visão Noturna; aqui, o golpe fatal):
// - um golpe que mataria e que tira mais de 8 corações de uma vez (depois da armadura) não mata: deixa 1 de vida e faz
//   o efeito do Totem da Imortalidade (a animação, as partículas e o som do vanilla) com a cura forte do revive do SMP
//   (ReviveHealing). Golpes de 8 corações ou menos matam normalmente. O vazio e o /kill passam direto.
//
// Construto (só os Anjos de Lore):
// - não fica caído com o PlayerRevive: morre de vez e deixa uma estátua de pedra dele, que vira pó em 2s;
// - não se afoga (o ar fica sempre cheio);
// - imune a todo fogo: chama comum, fogo da alma, fogo branco, lava, magma; nunca fica pegando fogo;
// - só come a fruta do próprio Deus (a Maçã Divina do juramento dele): qualquer outra comida (e o bolo) é recusada.
//   Poções e leite continuam. Os efeitos da fruta não estendem os que ele já tem (ver Oaths.bless).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Angels {
    // Mais de 8 corações de uma vez (e que mataria)
    private static final float FATAL_HIT = 16.0f;
    // O evento do Totem da Imortalidade: o cliente mostra o totem na tela, as partículas e toca o som
    private static final byte TOTEM_EVENT = 35;

    private Angels() {}

    public static boolean isAngel(Player player) {
        return player.getAttributeValue(AnjoRegistry.ANGEL) > 0.5;
    }

    public static boolean isConstruct(LivingEntity entity) {
        return entity instanceof Player player && player.getAttributeValue(AnjoRegistry.CONSTRUCT) > 0.5;
    }

    // ===== Cordeiro de Deus =====

    // LOWEST: com o dano final, depois de qualquer outra redução
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent.Pre event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !isAngel(player)
                || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        float health = player.getHealth();
        float damage = event.getNewDamage();
        if (damage <= FATAL_HIT || damage < health) {
            return;
        }
        event.setNewDamage(Math.max(0.0f, health - 1.0f));
        ReviveHealing.applyEffects(player);
        player.level().broadcastEntityEvent(player, TOTEM_EVENT);
    }

    // ===== Construto =====

    // A morte, antes de qualquer outro mod: HIGHEST, e registrado antes do PlayerRevive (também HIGHEST), que deixaria o
    // Construto caído. A morte é refeita pelo tipo de dano dele, que ele deixa passar (e aí cai em onDeath)
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDeathFirst(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && isConstruct(player)
                && PlayerReviveCompat.wouldDown(player, event.getSource())) {
            event.setCanceled(true);
            PlayerReviveCompat.dieForGood(player, event.getSource());
        }
    }

    // LOWEST: só a morte que ninguém impediu deixa a estátua
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && isConstruct(player)) {
            ConstructStatueEntity statue = ConstructStatueEntity.create(player);
            if (player.level().addFreshEntity(statue)) {
                statue.petrify();
            }
        }
    }

    // Fogo de todo tipo (a tag is_fire: chama, fogo da alma, fogo branco, lava, magma, bolas de fogo) e afogamento
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        DamageSource source = event.getSource();
        if (isConstruct(event.getEntity()) && (source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypes.DROWN))) {
            event.setCanceled(true);
        }
    }

    // O ar sempre cheio e nunca pegando fogo (sem a chama no corpo nem na tela)
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !isConstruct(player)) {
            return;
        }
        if (player.getAirSupply() < player.getMaxAirSupply()) {
            player.setAirSupply(player.getMaxAirSupply());
        }
        if (player.getRemainingFireTicks() > 0) {
            player.clearFire();
            player.setSharedFlagOnFire(false);
        }
    }

    // Só a fruta do próprio Deus; nos dois lados (o atributo é sincronizado), o aviso só do servidor
    @SubscribeEvent
    public static void onStartEating(LivingEntityUseItemEvent.Start event) {
        if (!(event.getEntity() instanceof Player player) || !isConstruct(player)) {
            return;
        }
        ItemStack stack = event.getItem();
        if (stack.getFoodProperties(player) == null || isOwnFruit(player, stack)) {
            return;
        }
        event.setCanceled(true);
        refuse(player);
    }

    // O bolo é comido com o clique no bloco
    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (!isConstruct(player) || !player.canEat(false) || player.getItemInHand(event.getHand()).is(ItemTags.CANDLES)) {
            return;
        }
        Block block = player.level().getBlockState(event.getPos()).getBlock();
        if (block instanceof CakeBlock || block instanceof CandleCakeBlock) {
            event.setUseBlock(TriState.FALSE);
            refuse(player);
        }
    }

    private static boolean isOwnFruit(Player player, ItemStack stack) {
        Oath oath = Oath.of(player);
        return oath != null && stack.getItem() instanceof DivineAppleItem apple && apple.god() == oath;
    }

    private static void refuse(Player player) {
        if (player instanceof ServerPlayer) {
            player.displayClientMessage(Component.translatable("message.megusmp_origins.construct.cant_eat")
                    .withStyle(ChatFormatting.GRAY), true);
        }
    }
}
