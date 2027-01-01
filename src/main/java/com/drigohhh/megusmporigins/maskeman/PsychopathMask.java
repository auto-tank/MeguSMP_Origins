package com.drigohhh.megusmporigins.maskeman;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.maskeman.Masks.Mask;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.util.Modifiers;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Predicate;

// Máscara do Psicopata (/megusmp_origins_mask psycho): o Maskeman parte para cima de todo mundo, sem ligar para a própria
// proteção. Com ela no rosto:
// - ataca 30% mais rápido e todo golpe dele (de perto ou de longe) põe fogo no alvo por 4s, como o Aspecto Flamejante I;
// - cada ataque carregado vem com um segundo golpe da mão secundária logo em seguida, com o dano e os encantamentos do que
//   estiver nela (de mão vazia, um soco);
// - a armadura vale metade, e ele perde todo bônus de velocidade de movimento que não venha de um efeito (Velocidade de
//   poção ou de sinalizador): ficam a corrida e as lentidões;
// - num raio de 10 blocos, as criaturas passivas não domesticadas fogem dele, as neutras não domesticadas ficam bravas
//   com ele e as hostis que o enxergam largam quem estiverem atacando para ir atrás dele. Aldeões que o enxergam (até 16
//   blocos) ficam irritados (trocas mais caras por um tempo, pela reputação vanilla) e golens de ferro o atacam;
// - endermen, piglins zumbis e qualquer criatura com nametag não são afetados.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class PsychopathMask {
    private static final double ATTACK_SPEED_BONUS = 0.3;
    private static final double ARMOR_CUT = -0.5;
    // Aspecto Flamejante I
    private static final int FIRE_TICKS = 4 * 20;
    private static final float CHARGED_ATTACK = 0.9f;
    // O jeito das criaturas por perto é refeito a cada meio segundo
    private static final int BEHAVIOR_TICKS = 10;
    private static final double BEHAVIOR_RADIUS = 10.0;
    private static final double SIGHT_RADIUS = 16.0;
    private static final int FLEE_DISTANCE = 16;
    private static final int FLEE_HEIGHT = 7;
    private static final double FLEE_SPEED = 1.5;
    // Irritação de cada aldeão: um pouco de fofoca negativa (a mesma de quando se bate num aldeão) a cada 30s à vista
    private static final int IRRITATION = 10;
    private static final int IRRITATION_TICKS = 30 * 20;
    private static final ResourceLocation SPRINTING_ID = ResourceLocation.withDefaultNamespace("sprinting");

    private static final ResourceLocation ATTACK_SPEED_ID = MeguSMPOrigins.id("psycho_attack_speed");
    private static final ResourceLocation ARMOR_ID = MeguSMPOrigins.id("psycho_armor");
    private static final ResourceLocation NO_SPEED_ID = MeguSMPOrigins.id("psycho_no_speed");

    // O golpe da mão secundária deste tick (quem atacou → alvo e carga do ataque), dado depois do principal (só no
    // servidor)
    private record OffhandHit(UUID target, float strength) {}

    private static final Map<UUID, OffhandHit> PENDING_OFFHAND = new HashMap<>();
    private static final Map<Villager, Long> IRRITATED = new WeakHashMap<>();

    private PsychopathMask() {}

    // Vale nos dois lados
    public static boolean isPsycho(Player player) {
        return Masks.mask(player) == Mask.PSYCHO;
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        OffhandHit offhand = PENDING_OFFHAND.remove(player.getUUID());
        if (!isPsycho(player)) {
            Modifiers.remove(player, Attributes.ATTACK_SPEED, ATTACK_SPEED_ID);
            Modifiers.remove(player, Attributes.ARMOR, ARMOR_ID);
            Modifiers.remove(player, Attributes.MOVEMENT_SPEED, NO_SPEED_ID);
            return;
        }
        Modifiers.set(player, Attributes.ATTACK_SPEED, ATTACK_SPEED_ID, ATTACK_SPEED_BONUS, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        Modifiers.set(player, Attributes.ARMOR, ARMOR_ID, ARMOR_CUT, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        cancelSpeedBonuses(player);
        if (offhand != null) {
            offhandHit(player, offhand);
        }
        if (player.tickCount % BEHAVIOR_TICKS == 0 && !player.isSpectator() && !player.isCreative()) {
            provoke(player);
        }
    }

    // ===== Velocidade =====

    // Um modificador final que desfaz os bônus de velocidade que não vêm de efeitos nem da corrida
    private static void cancelSpeedBonuses(ServerPlayer player) {
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) {
            return;
        }
        double current = valueWith(speed, modifier -> !modifier.id().equals(NO_SPEED_ID));
        double allowed = valueWith(speed, modifier -> !modifier.id().equals(NO_SPEED_ID)
                && (modifier.amount() <= 0.0 || isAllowedSpeed(modifier.id())));
        double amount = current > 0.0 && allowed < current ? Math.round((allowed / current - 1.0) * 10000.0) / 10000.0 : 0.0;
        Modifiers.setOrRemove(player, Attributes.MOVEMENT_SPEED, NO_SPEED_ID, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }

    private static boolean isAllowedSpeed(ResourceLocation id) {
        return id.equals(SPRINTING_ID) || id.getPath().startsWith("effect.");
    }

    // A mesma conta do AttributeInstance vanilla, só com os modificadores escolhidos
    private static double valueWith(AttributeInstance instance, Predicate<AttributeModifier> filter) {
        double added = instance.getBaseValue();
        for (AttributeModifier modifier : instance.getModifiers()) {
            if (filter.test(modifier) && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) {
                added += modifier.amount();
            }
        }
        double value = added;
        for (AttributeModifier modifier : instance.getModifiers()) {
            if (filter.test(modifier) && modifier.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_BASE) {
                value += added * modifier.amount();
            }
        }
        for (AttributeModifier modifier : instance.getModifiers()) {
            if (filter.test(modifier) && modifier.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL) {
                value *= 1.0 + modifier.amount();
            }
        }
        return value;
    }

    // ===== Fogo e as duas mãos =====

    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        if (event.getSource().getEntity() instanceof ServerPlayer player && isPsycho(player)
                && !MediadorAllies.isAlly(player, event.getEntity())) {
            event.getEntity().igniteForTicks(FIRE_TICKS);
        }
    }

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && isPsycho(player) && event.getTarget() instanceof LivingEntity target
                && target.isAttackable() && !MediadorAllies.isAlly(player, target)) {
            float strength = player.getAttackStrengthScale(0.5f);
            if (strength >= CHARGED_ATTACK) {
                PENDING_OFFHAND.put(player.getUUID(), new OffhandHit(target.getUUID(), strength));
            }
        }
    }

    // O golpe da mão secundária: o dano de ataque dele trocando a arma da mão principal pela da secundária, com os
    // encantamentos dela. A invencibilidade do alvo é zerada só para esse golpe e depois volta como estava, para não
    // atrapalhar o próximo ataque principal.
    private static void offhandHit(ServerPlayer player, OffhandHit hit) {
        Entity entity = player.serverLevel().getEntity(hit.target());
        if (!(entity instanceof LivingEntity target) || !target.isAlive() || !player.isAlive()
                || !player.canInteractWithEntity(target, 1.0)) {
            return;
        }
        ItemStack offhand = player.getOffhandItem();
        float damage = (float) (player.getAttributeValue(Attributes.ATTACK_DAMAGE) - attackBonus(player.getMainHandItem())
                + attackBonus(offhand));
        damage *= 0.2f + hit.strength() * hit.strength() * 0.8f;
        DamageSource source = player.damageSources().playerAttack(player);
        damage = EnchantmentHelper.modifyDamage(player.serverLevel(), offhand, target, source, damage);

        player.swing(InteractionHand.OFF_HAND, true);
        int invulnerability = target.invulnerableTime;
        target.invulnerableTime = 0;
        boolean hurt = target.hurt(source, damage);
        target.invulnerableTime = invulnerability;
        if (hurt && isWeapon(offhand)) {
            offhand.hurtAndBreak(1, player, EquipmentSlot.OFFHAND);
        }
    }

    private static double attackBonus(ItemStack stack) {
        double[] bonus = {0.0};
        stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.value() == Attributes.ATTACK_DAMAGE.value() && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) {
                bonus[0] += modifier.amount();
            }
        });
        return bonus[0];
    }

    private static boolean isWeapon(ItemStack stack) {
        return stack.isDamageableItem()
                && (stack.getItem() instanceof TieredItem || stack.getItem() instanceof TridentItem || stack.getItem() instanceof MaceItem);
    }

    // ===== As criaturas por perto =====

    private static void provoke(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        AABB area = player.getBoundingBox().inflate(SIGHT_RADIUS);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, area, Mob::isAlive)) {
            if (mob.hasCustomName() || mob instanceof EnderMan || mob instanceof ZombifiedPiglin || Masks.isTamed(mob)) {
                continue;
            }
            double distance = mob.distanceTo(player);
            if (mob instanceof Villager villager) {
                if (distance <= SIGHT_RADIUS && villager.hasLineOfSight(player)) {
                    irritate(level, villager, player);
                }
            } else if (mob instanceof IronGolem) {
                if (distance <= SIGHT_RADIUS && mob.hasLineOfSight(player)) {
                    attack(mob, player);
                }
            } else if (distance > BEHAVIOR_RADIUS) {
                continue;
            } else if (mob instanceof NeutralMob || mob instanceof Enemy) {
                if (mob.hasLineOfSight(player)) {
                    attack(mob, player);
                }
            } else if ((mob instanceof Animal || mob instanceof WaterAnimal) && mob instanceof PathfinderMob pathfinder) {
                flee(pathfinder, player);
            }
        }
    }

    // Larga quem estiver atacando e vai atrás dele (as neutras ficam bravas como se ele as tivesse atacado)
    private static void attack(Mob mob, ServerPlayer player) {
        if (mob instanceof NeutralMob neutral) {
            neutral.setPersistentAngerTarget(player.getUUID());
            neutral.startPersistentAngerTimer();
        }
        if (mob.getTarget() != player) {
            mob.setTarget(player);
        }
    }

    // Corre para longe dele (refeito a cada meio segundo enquanto ele estiver perto)
    private static void flee(PathfinderMob mob, ServerPlayer player) {
        Vec3 away = DefaultRandomPos.getPosAway(mob, FLEE_DISTANCE, FLEE_HEIGHT, player.position());
        if (away != null) {
            mob.getNavigation().moveTo(away.x, away.y, away.z, FLEE_SPEED);
        }
    }

    private static void irritate(ServerLevel level, Villager villager, ServerPlayer player) {
        long now = level.getGameTime();
        Long last = IRRITATED.get(villager);
        if (last != null && now - last < IRRITATION_TICKS) {
            return;
        }
        IRRITATED.put(villager, now);
        villager.getGossips().add(player.getUUID(), GossipType.MINOR_NEGATIVE, IRRITATION);
        level.sendParticles(ParticleTypes.ANGRY_VILLAGER, villager.getX(), villager.getEyeY() + 0.3, villager.getZ(),
                3, 0.3, 0.2, 0.3, 0.0);
        level.playSound(null, villager.getX(), villager.getY(), villager.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0f, 1.0f);
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        PENDING_OFFHAND.remove(event.getEntity().getUUID());
    }
}
