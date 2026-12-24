package com.drigohhh.megusmporigins.particula;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.particula.ParticulaRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.ItemAttributeModifierEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Emissário do Piche, no toque da tecla (TarEmissary): cobre de piche a arma da mão (qualquer item com dano de ataque).
// - 1º toque (10% da barra): +1 de dano e +0,25 de velocidade de ataque por 1 minuto;
// - toques seguintes (20% cada): consertam 20% da durabilidade, cada golpe passa a dar Wither I por 10s e o 1 minuto
//   recomeça.
// O piche fica no item (componente megusmp_origins:tar_coat): vale na mão de quem estiver com ele. O item aparece escurecido
// (TarItemModels) e, quando o piche seca, volta ao normal. Recarga de 2s entre toques.
// No Domínio de Piche a 100%, a arma da mão ganha o 2º nível de graça (TarDomain).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class TarWeapons {
    public static final int DURATION_TICKS = 60 * 20;
    private static final double FIRST_COST = 10.0;
    private static final double NEXT_COST = 20.0;
    private static final double REPAIR_FRACTION = 0.2;
    private static final int PRESS_COOLDOWN_TICKS = 2 * 20;
    private static final int WITHER_TICKS = 10 * 20;
    private static final int SCAN_INTERVAL = 20;
    private static final ResourceLocation DAMAGE_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "tar_coat_damage");
    private static final ResourceLocation SPEED_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "tar_coat_speed");

    // Só no servidor: o gameTime do último toque que cobriu uma arma
    private static final Map<UUID, Long> LAST_COAT = new HashMap<>();

    private TarWeapons() {}

    // Qualquer item com dano de ataque (espadas, machados, picaretas, pás, enxadas, tridente, maça, armas de mods...)
    public static boolean canCoat(ItemStack stack) {
        return !stack.isEmpty() && stack.getAttributeModifiers().modifiers().stream()
                .anyMatch(entry -> entry.attribute().value() == Attributes.ATTACK_DAMAGE.value());
    }

    // O piche ainda molhado na arma, ou null
    @Nullable
    public static TarCoat activeCoat(ItemStack stack, long gameTime) {
        TarCoat coat = stack.get(ParticulaRegistry.TAR_COAT.get());
        return coat != null && coat.activeAt(gameTime) ? coat : null;
    }

    // O toque na tecla
    static void coatHeld(ServerPlayer player) {
        long now = player.level().getGameTime();
        Long last = LAST_COAT.get(player.getUUID());
        if (last != null && now - last < PRESS_COOLDOWN_TICKS) {
            return;
        }
        ItemStack stack = player.getMainHandItem();
        if (!canCoat(stack)) {
            player.displayClientMessage(Component.literal("Segure uma arma para cobri-la de piche"), true);
            return;
        }
        TarCoat coat = activeCoat(stack, now);
        double cost = coat == null ? FIRST_COST : NEXT_COST;
        if (!TarStock.spend(player, cost)) {
            player.displayClientMessage(Component.literal("Piche insuficiente: precisa de " + (int) cost + "% da barra"), true);
            return;
        }
        LAST_COAT.put(player.getUUID(), now);
        apply(stack, coat == null ? 1 : 2, now, coat != null);
        effects(player);
        player.displayClientMessage(Component.literal(coat == null
                ? "Arma coberta de piche por 1 minuto"
                : "Piche reforçado: arma consertada e golpes que murcham").withStyle(ChatFormatting.DARK_GRAY), true);
    }

    // Domínio de Piche a 100%: a arma da mão fica com o 2º nível de graça enquanto ele durar (e mais 1 minuto)
    static void coatFree(ServerPlayer player) {
        ItemStack stack = player.getMainHandItem();
        if (!canCoat(stack)) {
            return;
        }
        long now = player.level().getGameTime();
        TarCoat coat = activeCoat(stack, now);
        if (coat == null || coat.level() < 2) {
            apply(stack, 2, now, true);
            effects(player);
        } else if (coat.expiresAt() - now < DURATION_TICKS - 10 * 20) {
            // Renova a cada 10s (não todo tick, para o item não mudar o tempo todo)
            stack.set(ParticulaRegistry.TAR_COAT.get(), new TarCoat(2, now + DURATION_TICKS));
        }
    }

    private static void apply(ItemStack stack, int level, long now, boolean repair) {
        stack.set(ParticulaRegistry.TAR_COAT.get(), new TarCoat(Math.min(level, 2), now + DURATION_TICKS));
        if (repair && stack.isDamageableItem()) {
            int amount = (int) Math.ceil(stack.getMaxDamage() * REPAIR_FRACTION);
            stack.setDamageValue(Math.max(0, stack.getDamageValue() - amount));
        }
    }

    private static void effects(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        level.sendParticles(ParticleTypes.SQUID_INK, player.getX(), player.getY() + 1.0, player.getZ(),
                10, 0.3, 0.3, 0.3, 0.02);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.PLAYERS, 1.0f, 0.6f);
    }

    // O bônus de quem segura a arma pichada (na mão principal). O piche seco é tirado do item (onPlayerTick)
    @SubscribeEvent
    public static void onItemAttributes(ItemAttributeModifierEvent event) {
        if (!event.getItemStack().has(ParticulaRegistry.TAR_COAT.get())) {
            return;
        }
        event.addModifier(Attributes.ATTACK_DAMAGE,
                new AttributeModifier(DAMAGE_ID, 1.0, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
        event.addModifier(Attributes.ATTACK_SPEED,
                new AttributeModifier(SPEED_ID, 0.25, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
    }

    // O piche seca: sai dos itens dos jogadores (e com ele o bônus). Num baú ou no chão ele sai quando alguém pegar
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide || player.tickCount % SCAN_INTERVAL != 0) {
            return;
        }
        long now = player.level().getGameTime();
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            dry(inventory.getItem(i), now);
        }
        dry(player.containerMenu.getCarried(), now);
    }

    private static void dry(ItemStack stack, long now) {
        TarCoat coat = stack.get(ParticulaRegistry.TAR_COAT.get());
        if (coat != null && !coat.activeAt(now)) {
            stack.remove(ParticulaRegistry.TAR_COAT.get());
        }
    }

    // 2º nível: o golpe corpo a corpo murcha quem é atingido, menos os aliados
    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        DamageSource source = event.getSource();
        if (event.getNewDamage() <= 0 || !(source.getEntity() instanceof LivingEntity attacker)
                || source.getDirectEntity() != attacker || attacker.level().isClientSide) {
            return;
        }
        TarCoat coat = activeCoat(attacker.getMainHandItem(), attacker.level().getGameTime());
        if (coat != null && coat.level() >= 2
                && !(attacker instanceof ServerPlayer player && MediadorAllies.isAlly(player, event.getEntity()))) {
            event.getEntity().addEffect(new MobEffectInstance(MobEffects.WITHER, WITHER_TICKS, 0), attacker);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_COAT.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        LAST_COAT.clear();
    }
}
