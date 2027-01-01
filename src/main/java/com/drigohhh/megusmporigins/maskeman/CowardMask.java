package com.drigohhh.megusmporigins.maskeman;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.maskeman.Masks.Mask;
import com.drigohhh.megusmporigins.util.Modifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CrafterMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CrafterBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// Máscara do Covarde (/megusmp_origins_mask coward): o Maskeman abandona o ataque e só pensa em fugir. Com ela no rosto:
// - fabrica só no inventário: nenhuma tela com grade de craft fica aberta (a Mesa de Trabalho, o Crafter, as mesas de
//   mods com a tela ou o slot de resultado de craft vanilla e as mochilas e baús do Sophisticated com o upgrade de craft);
// - não tira mais de 3 corações (6 de dano, o de uma espada de ferro) por golpe de criaturas hostis, neutras ou
//   jogadores, com qualquer arma ou flecha; as passivas levam o dano normal;
// - o soco de mão vazia empurra forte o alvo e, carregado, joga ele mesmo para trás;
// - +30% de velocidade e Super Pulo II, como modificadores de atributo (sem ícone, e o leite não tira): com uma poção de
//   Velocidade ou de Super Pulo, vale só o que for mais forte, a poção ou a máscara;
// - anda e corre por cima da água (CowardMaskClient) e pode laçar criaturas e jogadores (Lasso).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class CowardMask {
    private static final float MAX_DAMAGE = 6.0f;
    // +30% de velocidade e Super Pulo II; o que cada nível das poções vanilla dá
    private static final double SPEED_BONUS = 0.3;
    private static final double SPEED_PER_POTION_LEVEL = 0.2;
    private static final double JUMP_BONUS = 0.2;
    private static final double JUMP_PER_POTION_LEVEL = 0.1;
    private static final double SAFE_FALL_BONUS = 2.0;
    private static final double SAFE_FALL_PER_POTION_LEVEL = 1.0;
    // O empurrão do soco (como Repulsão III) e o recuo dele, só nos socos carregados
    private static final double PUNCH_KNOCKBACK = 3.0;
    private static final double RECOIL = 1.0;
    private static final float CHARGED_ATTACK = 0.9f;

    private static final ResourceLocation SPEED_ID = MeguSMPOrigins.id("coward_speed");
    private static final ResourceLocation JUMP_ID = MeguSMPOrigins.id("coward_jump");
    private static final ResourceLocation SAFE_FALL_ID = MeguSMPOrigins.id("coward_safe_fall");
    private static final ResourceLocation PUNCH_ID = MeguSMPOrigins.id("coward_punch");

    // Recuo dos socos deste tick (quem socou → onde estava o alvo), aplicado depois do golpe: o vanilla freia quem
    // empurra ao acertar, e isso comeria o recuo (só no servidor)
    private static final Map<UUID, Vec3> PENDING_RECOIL = new HashMap<>();
    // Os métodos achados por reflexão em cada classe de tela (vazio quando a classe não tem)
    private record MethodKey(Class<?> type, String name) {}
    private static final Map<MethodKey, Optional<Method>> METHODS = new HashMap<>();

    private CowardMask() {}

    // Vale nos dois lados
    public static boolean isCoward(Player player) {
        return Masks.mask(player) == Mask.COWARD;
    }

    // ===== Velocidade, pulo e o soco =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Vec3 recoilFrom = PENDING_RECOIL.remove(player.getUUID());
        if (!isCoward(player)) {
            Modifiers.remove(player, Attributes.MOVEMENT_SPEED, SPEED_ID);
            Modifiers.remove(player, Attributes.JUMP_STRENGTH, JUMP_ID);
            Modifiers.remove(player, Attributes.SAFE_FALL_DISTANCE, SAFE_FALL_ID);
            Modifiers.remove(player, Attributes.ATTACK_KNOCKBACK, PUNCH_ID);
            return;
        }
        // Velocidade: a máscara leva o total a 1,3x, a não ser que a poção já leve mais longe
        int speedLevels = potionLevels(player.getEffect(MobEffects.MOVEMENT_SPEED));
        double speed = Math.max(0.0, (1.0 + SPEED_BONUS) / (1.0 + SPEED_PER_POTION_LEVEL * speedLevels) - 1.0);
        Modifiers.setOrRemove(player, Attributes.MOVEMENT_SPEED, SPEED_ID, speed, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        // Super Pulo II: o mesmo pulo e a mesma queda segura da poção, menos o que a poção já der
        int jumpLevels = potionLevels(player.getEffect(MobEffects.JUMP));
        double jump = Math.max(0.0, JUMP_BONUS - JUMP_PER_POTION_LEVEL * jumpLevels);
        double safeFall = Math.max(0.0, SAFE_FALL_BONUS - SAFE_FALL_PER_POTION_LEVEL * jumpLevels);
        Modifiers.setOrRemove(player, Attributes.JUMP_STRENGTH, JUMP_ID, jump, AttributeModifier.Operation.ADD_VALUE);
        Modifiers.setOrRemove(player, Attributes.SAFE_FALL_DISTANCE, SAFE_FALL_ID, safeFall, AttributeModifier.Operation.ADD_VALUE);
        // O empurrão forte só de mão vazia
        double punch = player.getMainHandItem().isEmpty() ? PUNCH_KNOCKBACK : 0.0;
        Modifiers.setOrRemove(player, Attributes.ATTACK_KNOCKBACK, PUNCH_ID, punch, AttributeModifier.Operation.ADD_VALUE);

        if (recoilFrom != null) {
            player.knockback(RECOIL, recoilFrom.x - player.getX(), recoilFrom.z - player.getZ());
            player.hurtMarked = true;
        }
        // Um upgrade de craft pode entrar com a mochila já aberta
        if (player.containerMenu != player.inventoryMenu && hasCraftingGrid(player.containerMenu)) {
            player.closeContainer();
            refuseCrafting(player);
        }
    }

    private static int potionLevels(MobEffectInstance effect) {
        return effect == null ? 0 : effect.getAmplifier() + 1;
    }

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && isCoward(player) && player.getMainHandItem().isEmpty()
                && event.getTarget() instanceof LivingEntity target && target.isAttackable()
                && player.getAttackStrengthScale(0.5f) >= CHARGED_ATTACK) {
            PENDING_RECOIL.put(player.getUUID(), target.position());
        }
    }

    // ===== Teto de dano =====

    // LOWEST: depois de tudo que aumenta o golpe (crítico, encantamentos, outros mods)
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().getEntity() instanceof Player attacker && isCoward(attacker) && isFightable(event.getEntity())
                && event.getAmount() > MAX_DAMAGE) {
            event.setAmount(MAX_DAMAGE);
        }
    }

    // Hostis, neutras (lobos, golens de ferro, abelhas, endermen...) e jogadores; o resto é passivo
    private static boolean isFightable(LivingEntity target) {
        return target instanceof Enemy || target instanceof NeutralMob || target instanceof Player
                || target.getType().getCategory() == MobCategory.MONSTER;
    }

    // ===== Fabricar só no inventário =====

    // A Mesa de Trabalho e o Crafter nem abrem (nos dois lados, para a tela não piscar)
    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Block block = event.getLevel().getBlockState(event.getPos()).getBlock();
        if (isCoward(event.getEntity()) && (block instanceof CraftingTableBlock || block instanceof CrafterBlock)) {
            event.setUseBlock(TriState.FALSE);
            if (event.getEntity() instanceof ServerPlayer player) {
                refuseCrafting(player);
            }
        }
    }

    // Qualquer outra tela com grade de craft fecha assim que abre
    @SubscribeEvent
    public static void onContainerOpen(PlayerContainerEvent.Open event) {
        if (event.getEntity() instanceof ServerPlayer player && isCoward(player) && hasCraftingGrid(event.getContainer())) {
            player.closeContainer();
            refuseCrafting(player);
        }
    }

    private static void refuseCrafting(ServerPlayer player) {
        player.displayClientMessage(Component.literal("Você é muito covarde para tentar fazer isso agora."), true);
    }

    // A grade de craft se reconhece pelo slot de resultado de craft vanilla (ResultSlot), que as mesas de mods também usam
    private static boolean hasCraftingGrid(AbstractContainerMenu menu) {
        if (menu instanceof CraftingMenu || menu instanceof CrafterMenu) {
            return true;
        }
        for (Slot slot : menu.slots) {
            if (slot instanceof ResultSlot) {
                return true;
            }
        }
        for (Object container : upgradeContainers(menu)) {
            for (Object slot : slotsOf(container)) {
                if (slot instanceof ResultSlot) {
                    return true;
                }
            }
        }
        return false;
    }

    // O Sophisticated (mochilas e baús) guarda os slots dos upgrades fora da lista de slots da tela. Eles são lidos por
    // reflexão, pelos nomes públicos getUpgradeContainers() e getSlots(), sem depender do mod: se ele mudar esses nomes
    // numa atualização, as mochilas com upgrade de craft só deixam de ser fechadas
    private static Collection<?> upgradeContainers(AbstractContainerMenu menu) {
        return invoke(menu, "getUpgradeContainers") instanceof Map<?, ?> containers ? containers.values() : List.of();
    }

    private static Collection<?> slotsOf(Object container) {
        return invoke(container, "getSlots") instanceof Collection<?> slots ? slots : List.of();
    }

    @Nullable
    private static Object invoke(Object target, String name) {
        Optional<Method> method = METHODS.computeIfAbsent(new MethodKey(target.getClass(), name), CowardMask::findMethod);
        if (method.isEmpty()) {
            return null;
        }
        try {
            return method.get().invoke(target);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static Optional<Method> findMethod(MethodKey key) {
        try {
            return Optional.of(key.type().getMethod(key.name()));
        } catch (NoSuchMethodException | SecurityException e) {
            return Optional.empty();
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        PENDING_RECOIL.remove(event.getEntity().getUUID());
    }
}
