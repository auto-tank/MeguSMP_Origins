package com.drigohhh.megusmporigins.aversaozelo;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.aversaozelo.AversaoZeloRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Proteção de Corrente (a passiva da Aversão e Zelo): atacado (por uma criatura, um jogador ou um projétil deles) enquanto
// carrega, lança ou mantém presa qualquer uma das correntes, as duas largam o que faziam (AversionZeal.interruptAll) e
// se enrolam no corpo do dono (desenhadas pelo cliente com o bit FLAG_GUARD). Por GUARD_TICKS ele fica imóvel (sem andar,
// pular ou ser empurrado), com Cegueira e Resistência III. A Resistência entra antes do dano ser calculado, então já vale
// para o golpe que disparou a defesa. Recarga de 30s a partir do uso, com o relógio da cota de malha acima da fome.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class ChainGuard {
    private static final int GUARD_TICKS = 2 * 20;
    private static final int COOLDOWN_TICKS = 30 * 20;
    // No Evoluído (a Apatia), a proteção volta mais rápido
    private static final int EVOLVED_COOLDOWN_TICKS = 20 * 20;
    private static final int RESISTANCE_AMPLIFIER = 2;

    private static final ResourceLocation SPEED_ID = id("chain_guard_speed");
    private static final ResourceLocation JUMP_ID = id("chain_guard_jump");
    private static final ResourceLocation KNOCKBACK_ID = id("chain_guard_knockback");

    // Só no servidor: o gameTime em que a defesa de cada um acaba
    private static final Map<UUID, Long> GUARDING = new HashMap<>();

    private ChainGuard() {}

    public static boolean isGuarding(ServerPlayer player) {
        return GUARDING.containsKey(player.getUUID());
    }

    // LOWEST: só golpes que vão mesmo acontecer (outros handlers podem ter cancelado antes)
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !AversionZeal.isAversaoZelo(player)
                || isGuarding(player)) {
            return;
        }
        Entity attacker = event.getSource().getEntity();
        if (attacker == null || attacker == player || !AversionZeal.isUsingSkill(player)) {
            return;
        }
        long now = player.level().getGameTime();
        long used = player.getData(AversaoZeloRegistry.GUARD_USED);
        if (used != 0L && now < used + cooldown(player)) {
            return;
        }
        activate(player, now);
    }

    private static int cooldown(ServerPlayer player) {
        return Parasitism.isEvolved(player) ? EVOLVED_COOLDOWN_TICKS : COOLDOWN_TICKS;
    }

    private static void activate(ServerPlayer player, long now) {
        GUARDING.put(player.getUUID(), now + GUARD_TICKS);
        player.setData(AversaoZeloRegistry.GUARD_USED, now);
        AversionZeal.interruptAll(player);

        player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, GUARD_TICKS, 0, false, true, true));
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, GUARD_TICKS, RESISTANCE_AMPLIFIER, false, true, true));
        setModifier(player, Attributes.MOVEMENT_SPEED, SPEED_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        setModifier(player, Attributes.JUMP_STRENGTH, JUMP_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        setModifier(player, Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK_ID, 1.0, AttributeModifier.Operation.ADD_VALUE);
        if (player.isFallFlying()) {
            player.stopFallFlying();
        }
        Vec3 motion = player.getDeltaMovement();
        player.setDeltaMovement(0.0, Math.min(motion.y, 0.0), 0.0);
        player.hurtMarked = true;

        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_CHAIN.value(),
                SoundSource.PLAYERS, 1.2f, 0.7f);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_PLACE,
                SoundSource.PLAYERS, 1.2f, 0.6f);
        player.serverLevel().sendParticles(ParticleTypes.CRIT, player.getX(), player.getY(0.5), player.getZ(), 12,
                0.4, 0.6, 0.4, 0.05);
    }

    private static void end(ServerPlayer player) {
        GUARDING.remove(player.getUUID());
        removeModifier(player, Attributes.MOVEMENT_SPEED, SPEED_ID);
        removeModifier(player, Attributes.JUMP_STRENGTH, JUMP_ID);
        removeModifier(player, Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK_ID);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_FALL,
                SoundSource.PLAYERS, 0.8f, 1.0f);
    }

    // O fim da defesa e o relógio (ligado nos 2s da defesa, depois o resto dos 30s)
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        long now = player.level().getGameTime();
        Long guardEnd = GUARDING.get(player.getUUID());
        if (guardEnd != null && (now >= guardEnd || !AversionZeal.isAversaoZelo(player))) {
            end(player);
            guardEnd = null;
        }
        long used = player.getData(AversaoZeloRegistry.GUARD_USED);
        int cooldown = cooldown(player);
        SkillClocks.sync(player, SkillClock.CHAIN_GUARD, AversionZeal.isAversaoZelo(player),
                guardEnd == null ? 0L : guardEnd, GUARD_TICKS, 0L, 0,
                used == 0L ? 0L : used + cooldown, cooldown - GUARD_TICKS);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && isGuarding(player)) {
            end(player);
        }
    }

    // Os modificadores são temporários (não ficam salvos), mas a conta sai junto
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && isGuarding(player)) {
            end(player);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        GUARDING.clear();
    }

    private static void setModifier(ServerPlayer player, Holder<Attribute> attribute, ResourceLocation id, double amount,
                                    AttributeModifier.Operation operation) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance != null) {
            instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, operation));
        }
    }

    private static void removeModifier(ServerPlayer player, Holder<Attribute> attribute, ResourceLocation id) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance != null) {
            instance.removeModifier(id);
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, path);
    }
}
