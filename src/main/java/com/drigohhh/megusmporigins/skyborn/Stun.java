package com.drigohhh.megusmporigins.skyborn;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.skyborn.SkybornRegistry;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Atordoado (o puxão do Paradeiro dos Sonhos e a bolha do Ultimato): não anda, não pula, não bate e não usa nem mexe em
// nada até acabar (o que ele já estava usando, como comer ou o escudo, é interrompido). Flutuando (floating), também
// não cai: fica parado no ar.
// - Jogadores: modificadores temporários de velocidade, pulo e gravidade (e a marca megusmp_origins:stunned, que faz o cliente
//   segurar os comandos, ver SkybornClient), e os eventos de ataque e de uso são cancelados aqui.
// - Mobs: ficam sem IA (e sem gravidade, flutuando) e voltam como estavam no fim.
// Só no servidor.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Stun {
    private static final ResourceLocation SPEED_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "stun_speed");
    private static final ResourceLocation JUMP_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "stun_jump");
    private static final ResourceLocation GRAVITY_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "stun_gravity");
    private static final ResourceLocation MARK_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "stun_mark");

    private static final class State {
        long until;
        boolean floating;
        final boolean hadNoAi;
        final boolean hadNoGravity;

        State(long until, boolean floating, boolean hadNoAi, boolean hadNoGravity) {
            this.until = until;
            this.floating = floating;
            this.hadNoAi = hadNoAi;
            this.hadNoGravity = hadNoGravity;
        }
    }

    private static final Map<LivingEntity, State> STUNNED = new HashMap<>();

    private Stun() {}

    // Atordoa por ticks (renova se já estava; flutuando vale se qualquer um dos dois pediu)
    public static void apply(LivingEntity entity, int ticks, boolean floating) {
        if (entity.level().isClientSide) {
            return;
        }
        long until = entity.level().getGameTime() + ticks;
        State state = STUNNED.get(entity);
        if (state != null) {
            state.until = Math.max(state.until, until);
            state.floating |= floating;
        } else {
            boolean hadNoAi = entity instanceof Mob mob && mob.isNoAi();
            state = new State(until, floating, hadNoAi, entity.isNoGravity());
            STUNNED.put(entity, state);
        }
        hold(entity, state);
    }

    public static boolean isStunned(Entity entity) {
        return entity instanceof LivingEntity living && STUNNED.containsKey(living);
    }

    public static void release(LivingEntity entity) {
        State state = STUNNED.remove(entity);
        if (state == null) {
            return;
        }
        if (entity instanceof Player player) {
            removeModifier(player, Attributes.MOVEMENT_SPEED, SPEED_ID);
            removeModifier(player, Attributes.JUMP_STRENGTH, JUMP_ID);
            removeModifier(player, Attributes.GRAVITY, GRAVITY_ID);
            removeModifier(player, SkybornRegistry.STUNNED, MARK_ID);
        } else if (entity instanceof Mob mob) {
            mob.setNoAi(state.hadNoAi);
            mob.setNoGravity(state.hadNoGravity);
        }
    }

    private static void hold(LivingEntity entity, State state) {
        if (entity instanceof Player player) {
            interruptUse(player);
            setModifier(player, Attributes.MOVEMENT_SPEED, SPEED_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            setModifier(player, Attributes.JUMP_STRENGTH, JUMP_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            setModifier(player, SkybornRegistry.STUNNED, MARK_ID, 1.0, AttributeModifier.Operation.ADD_VALUE);
            if (state.floating) {
                setModifier(player, Attributes.GRAVITY, GRAVITY_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            }
        } else if (entity instanceof Mob mob) {
            mob.setNoAi(true);
            if (state.floating) {
                mob.setNoGravity(true);
            }
        }
        if (state.floating) {
            entity.setDeltaMovement(Vec3.ZERO);
            entity.hurtMarked = true;
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (STUNNED.isEmpty()) {
            return;
        }
        for (Map.Entry<LivingEntity, State> entry : List.copyOf(STUNNED.entrySet())) {
            LivingEntity entity = entry.getKey();
            State state = entry.getValue();
            if (entity.isRemoved() || !entity.isAlive() || entity.level().getGameTime() >= state.until) {
                release(entity);
                continue;
            }
            if (entity instanceof Player player) {
                interruptUse(player);
            }
            if (state.floating) {
                entity.setDeltaMovement(Vec3.ZERO);
                entity.hurtMarked = true;
            }
        }
    }

    // O que ele já estava usando (comendo, puxando o arco, o escudo levantado) para sem efeito; o cliente fica sabendo
    // pelo sync da entidade
    private static void interruptUse(Player player) {
        if (player.isUsingItem()) {
            player.stopUsingItem();
        }
    }

        private static void setModifier(Player player, Holder<Attribute> attribute, ResourceLocation id, double amount,
                                    AttributeModifier.Operation operation) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance != null) {
            instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, operation));
        }
    }

    private static void removeModifier(Player player, Holder<Attribute> attribute, ResourceLocation id) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance != null) {
            instance.removeModifier(id);
        }
    }

    // ===== Atordoado não bate nem usa nada =====

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttack(AttackEntityEvent event) {
        cancelIfStunned(event.getEntity(), event);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        cancelIfStunned(event.getEntity(), event);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        cancelIfStunned(event.getEntity(), event);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        cancelIfStunned(event.getEntity(), event);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        cancelIfStunned(event.getEntity(), event);
    }

    private static void cancelIfStunned(Player player, ICancellableEvent event) {
        if (!player.level().isClientSide && STUNNED.containsKey(player)) {
            event.setCanceled(true);
        }
    }

    // ===== Saída e desligamento =====

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            release(player);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (LivingEntity entity : List.copyOf(STUNNED.keySet())) {
            release(entity);
        }
        STUNNED.clear();
    }
}
