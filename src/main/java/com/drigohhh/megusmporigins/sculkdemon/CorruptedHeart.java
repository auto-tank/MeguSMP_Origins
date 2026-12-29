package com.drigohhh.megusmporigins.sculkdemon;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.sculkdemon.SculkDemonRegistry;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// Coração Corrompido: o Sculk Demon não come (powers nativos do NeoOrigins bloqueiam comida e regeneração natural; a
// exceção são as Maçãs Divinas, na tag megusmp_origins:sculk_demon_foods).
// Cada criatura que ele mata deixa almas no Coração. As almas guardadas funcionam como a saturação vanilla: tudo o
// que gastaria fome (correr, pular, bater, levar dano) gasta antes as almas, 1 alma a cada 4 de exaustão (1 ponto de
// fome no vanilla). Se a fome cair (reserva vazia), o Coração repõe 1 ponto por segundo assim que ganhar almas.
// Com a fileira cheia, as almas guardadas também curam como a saturação vanilla (a cura rápida de quem acabou de comer:
// até meio coração a cada 0,5s, 1,5 alma por ponto de vida). A regeneração natural vanilla continua desligada.
// Quanto mais almas guardadas, mais pesado o corpo: +1 de vida (meio coração) a cada 10 e +0,1 de dano a cada 5.
// A contagem é o valor base do atributo megusmp_origins:souls (salvo com o jogador e sincronizado para o HUD).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class CorruptedHeart {
    // 1 alma a cada 10 inteiros de vida máxima do mob abatido: quem tem menos de 10 (galinha, slime pequeno) não dá
    // nenhuma, e mobs grandes e chefes dão várias
    private static final float HEALTH_PER_SOUL = 10.0f;
    // Mesma conta do FoodData vanilla: a cada 4 de exaustão, 1 ponto de saturação ou de fome
    private static final float EXHAUSTION_PER_SOUL = 4.0f;
    private static final int FEED_INTERVAL = 20;
    // A cura rápida da saturação vanilla: a cada 10 ticks, até 1 ponto de vida por 6 de saturação
    private static final int REGEN_INTERVAL = 10;
    private static final float MAX_REGEN_SATURATION = 6.0f;
    private static final int MAX_FOOD = 20;
    private static final int SOULS_PER_HEALTH = 10;
    private static final int SOULS_PER_DAMAGE_STEP = 5;
    private static final double DAMAGE_PER_STEP = 0.1;

    private static final ResourceLocation HEALTH_BONUS =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "corrupted_heart_health");
    private static final ResourceLocation DAMAGE_BONUS =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "corrupted_heart_damage");

    private CorruptedHeart() {}

    // Vale nos dois lados: os atributos são sincronizados com o próprio jogador
    public static boolean hasCorruptedHeart(Player player) {
        return player.getAttributeValue(SculkDemonRegistry.CORRUPTED_HEART) > 0;
    }

    public static int getSouls(Player player) {
        return (int) player.getAttributeBaseValue(SculkDemonRegistry.SOULS);
    }

    private static void setSouls(Player player, int souls) {
        AttributeInstance instance = player.getAttribute(SculkDemonRegistry.SOULS);
        if (instance != null) {
            instance.setBaseValue(Mth.clamp(souls, 0, SculkDemonRegistry.SOUL_CAP));
        }
    }

    // LOWEST: só conta a morte se nenhum outro mod (totem, revive) a cancelou antes
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (!(event.getSource().getEntity() instanceof ServerPlayer player) || victim == player
                || victim instanceof ArmorStand || !hasCorruptedHeart(player)) {
            return;
        }
        int gained = (int) (victim.getMaxHealth() / HEALTH_PER_SOUL);
        if (gained < 1) {
            return;
        }
        setSouls(player, getSouls(player) + gained);
        applyBuffs(player);

        // As almas saem do corpo como no catalisador de sculk vanilla
        ServerLevel level = player.serverLevel();
        level.sendParticles(ParticleTypes.SCULK_SOUL, victim.getX(), victim.getY() + victim.getBbHeight() * 0.5,
                victim.getZ(), Math.min(gained, 10), 0.3, 0.3, 0.3, 0.05);
        level.playSound(null, victim.getX(), victim.getY(), victim.getZ(),
                SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.PLAYERS, 1.0f, 1.0f);
    }

    // Pre: antes do FoodData.tick vanilla, que gastaria essa exaustão na saturação ou na fome
    @SubscribeEvent
    public static void onPlayerTickPre(PlayerTickEvent.Pre event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !hasCorruptedHeart(player)) {
            return;
        }
        FoodData food = player.getFoodData();
        // Sem saturação: as almas guardadas fazem esse papel
        if (food.getSaturationLevel() > 0) {
            food.setSaturation(0.0f);
        }

        int souls = getSouls(player);
        float exhaustion = food.getExhaustionLevel();
        if (souls <= 0 || exhaustion < EXHAUSTION_PER_SOUL) {
            return;
        }
        int spent = Math.min(souls, (int) (exhaustion / EXHAUSTION_PER_SOUL));
        food.setExhaustion(exhaustion - spent * EXHAUSTION_PER_SOUL);
        setSouls(player, souls - spent);
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean heart = hasCorruptedHeart(player);
        if (heart && player.tickCount % REGEN_INTERVAL == 0) {
            regenerate(player);
        }
        if (player.tickCount % FEED_INTERVAL != 0) {
            return;
        }
        if (!heart) {
            removeBuffs(player);
            return;
        }

        // Com almas a fome quase não cai (a exaustão gasta as almas antes); se caiu, o Coração a repõe
        int souls = getSouls(player);
        FoodData food = player.getFoodData();
        if (souls > 0 && food.getFoodLevel() < MAX_FOOD) {
            food.eat(1, 0.0f);
            setSouls(player, souls - 1);
        }
        applyBuffs(player);
    }

    // A cura rápida de quem acabou de comer (a da saturação no FoodData.tick vanilla), com as almas guardadas no lugar da
    // saturação: fileira cheia, almas guardadas e vida faltando, cura até meio coração a cada 0,5s e gasta a mesma
    // exaustão do vanilla (que onPlayerTickPre tira das almas, 1 a cada 4). A regeneração natural vanilla continua
    // desligada (no_natural_regen no JSON); esta respeita a regra naturalRegeneration
    private static void regenerate(ServerPlayer player) {
        int souls = getSouls(player);
        if (souls <= 0 || !player.isHurt() || player.getFoodData().getFoodLevel() < MAX_FOOD
                || !player.level().getGameRules().getBoolean(GameRules.RULE_NATURAL_REGENERATION)) {
            return;
        }
        // Cada alma vale 1 ponto de saturação (os mesmos 4 de exaustão). Como no vanilla: com 6 ou mais, cura 1 ponto
        // de vida e gasta 6 de exaustão (1,5 alma); com menos, cura e gasta proporcionalmente
        float saturation = Math.min(souls, MAX_REGEN_SATURATION);
        player.heal(saturation / MAX_REGEN_SATURATION);
        player.causeFoodExhaustion(saturation);
    }

    // Ao morrer o Coração se esvazia (os buffs são modificadores temporários e não passam para o novo corpo)
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (event.isWasDeath()) {
            setSouls(event.getEntity(), 0);
        }
    }

    private static void applyBuffs(Player player) {
        int souls = getSouls(player);
        setBonus(player, Attributes.MAX_HEALTH, HEALTH_BONUS, souls / SOULS_PER_HEALTH);
        setBonus(player, Attributes.ATTACK_DAMAGE, DAMAGE_BONUS, (souls / SOULS_PER_DAMAGE_STEP) * DAMAGE_PER_STEP);
    }

    private static void removeBuffs(Player player) {
        setBonus(player, Attributes.MAX_HEALTH, HEALTH_BONUS, 0);
        setBonus(player, Attributes.ATTACK_DAMAGE, DAMAGE_BONUS, 0);
    }

    // Só mexe no atributo quando o valor muda, para não ressincronizar a cada segundo
    private static void setBonus(Player player, Holder<Attribute> attribute, ResourceLocation id, double amount) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier current = instance.getModifier(id);
        if (amount <= 0) {
            if (current != null) {
                instance.removeModifier(id);
            }
        } else if (current == null || current.amount() != amount) {
            instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_VALUE));
        }
    }
}
