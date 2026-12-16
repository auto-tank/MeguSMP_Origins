package com.drigohhh.megusmporigins.encrid;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.dwemer.LordOfTheDepths;
import com.drigohhh.megusmporigins.registry.encrid.EncridRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

// Filho das Profundezas, as duas partes:
// - Dentro de uma caverna a Encrid tem Pressa I e +15% de velocidade de movimento. Caverna é o mesmo que no Senhor das
//   Profundezas do Dwemer (LordOfTheDepths.isInCave): um bioma de caverna, ou pelo menos 5 blocos de terreno acima e
//   quase nenhuma luz do céu chegando. Olhado a cada 1s, como lá. A Pressa é a de 15s renovada e escondida de
//   EncridVision (ao sair, tira só ela, não a de uma poção ou de um beacon); a velocidade é um modificador temporário do
//   atributo (não fica salvo, então volta sozinho na próxima olhada depois de entrar no jogo ou renascer).
// - A dieta das cavernas: ao terminar de comer algo da tag megusmp_origins:encrid_cave_foods (Bagas Brilhantes e Ensopado de
//   Cogumelos, editável por datapack), ela recebe mais 40% da fome e da saturação daquela comida e Resistência I por 6s,
//   em qualquer lugar. A comida em si o vanilla já deu; aqui só entra o extra. A fome é inteira, então os 40% são
//   arredondados (bagas: +1, ensopado: +2); a saturação vai exata.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class DepthsChild {
    private static final int CHECK_INTERVAL = 20;
    private static final ResourceLocation CAVE_SPEED_ID =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "encrid_cave_speed");
    private static final double CAVE_SPEED = 0.15;
    private static final float FOOD_BONUS = 0.4f;
    private static final int RESISTANCE_TICKS = 6 * 20;

    // Quem está com a Pressa e a velocidade da caverna (só no servidor)
    private static final Set<UUID> IN_CAVE = new HashSet<>();

    private DepthsChild() {}

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % CHECK_INTERVAL != 0) {
            return;
        }
        UUID id = player.getUUID();
        if (SeismicEcholocation.isEncrid(player) && !player.isSpectator() && LordOfTheDepths.isInCave(player)) {
            EncridVision.renew(player, MobEffects.DIG_SPEED);
            AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
            if (speed != null && !speed.hasModifier(CAVE_SPEED_ID)) {
                speed.addTransientModifier(new AttributeModifier(CAVE_SPEED_ID, CAVE_SPEED,
                        AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
            }
            IN_CAVE.add(id);
        } else if (IN_CAVE.remove(id)) {
            EncridVision.removeOurs(player, MobEffects.DIG_SPEED);
            AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
            if (speed != null) {
                speed.removeModifier(CAVE_SPEED_ID);
            }
        }
    }

    // O item do evento é a cópia da pilha de antes de comer, com a comida ainda nela
    @SubscribeEvent
    public static void onFinishEating(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !SeismicEcholocation.isEncrid(player)) {
            return;
        }
        ItemStack eaten = event.getItem();
        if (!eaten.is(EncridRegistry.CAVE_FOODS)) {
            return;
        }
        FoodProperties food = eaten.getFoodProperties(player);
        if (food == null) {
            return;
        }
        FoodData data = player.getFoodData();
        int level = Math.min(20, data.getFoodLevel() + Math.round(food.nutrition() * FOOD_BONUS));
        data.setFoodLevel(level);
        data.setSaturation(Math.min(level, data.getSaturationLevel() + food.saturation() * FOOD_BONUS));
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, RESISTANCE_TICKS, 0, false, false, true));
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        IN_CAVE.remove(event.getEntity().getUUID());
    }
}
