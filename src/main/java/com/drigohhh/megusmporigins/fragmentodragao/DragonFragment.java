package com.drigohhh.megusmporigins.fragmentodragao;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.fragmentodragao.FragmentoDragaoRegistry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;

// Fragmento de Dragão: o que as três habilidades dividem. As teclas do NeoOrigins só rodam /megusmp_origins_dragon_claws (Me Dá a
// Mão?, DragonClaws) e /megusmp_origins_purple_breath (Hálito Púrpura Flamejante, PurpleBreath); a passiva (Coisas que Continuam
// Aqui) é a ThingsThatRemain. As recargas são do MeguSMP Origins (cooldown_ticks 0 no JSON), com os relógios acima da fome.
// O estado que os clientes precisam ver (as garras, o agarrão, o fôlego e as chamas) vai nos bits do valor base do
// atributo sincronizado megusmp_origins:dragon_fragment_flags, refeito a cada tick depois das skills.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class DragonFragment {
    public static final int FLAG_CLAWS = 1;
    public static final int FLAG_GRIPPING = 2;
    public static final int FLAG_INHALING = 4;
    public static final int FLAG_BREATHING = 8;

    private DragonFragment() {}

    // Vale nos dois lados: os atributos são sincronizados
    public static boolean isFragment(Player player) {
        return player.getAttributes().hasAttribute(FragmentoDragaoRegistry.FRAGMENTO_DO_DRAGAO)
                && player.getAttributeValue(FragmentoDragaoRegistry.FRAGMENTO_DO_DRAGAO) > 0;
    }

    public static boolean hasFlag(Player player, int flag) {
        return player.getAttributes().hasAttribute(FragmentoDragaoRegistry.DRAGON_FLAGS)
                && ((int) player.getAttributeBaseValue(FragmentoDragaoRegistry.DRAGON_FLAGS) & flag) != 0;
    }

    // De onde saem o fôlego e as chamas: logo à frente e um pouco abaixo dos olhos
    public static Vec3 mouth(Player player) {
        return player.getEyePosition().add(player.getLookAngle().scale(0.3)).subtract(0.0, 0.12, 0.0);
    }

    public static DamageSource damage(Level level, ResourceKey<DamageType> type, @Nullable Entity direct,
                                      @Nullable Entity causing) {
        return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type),
                direct, causing);
    }

    // LOW: depois das skills deste tick
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        int flags = 0;
        if (isFragment(player)) {
            if (DragonClaws.isOut(player)) {
                flags |= FLAG_CLAWS;
            }
            if (DragonClaws.isGripping(player)) {
                flags |= FLAG_GRIPPING;
            }
            if (PurpleBreath.isInhaling(player)) {
                flags |= FLAG_INHALING;
            }
            if (PurpleBreath.isBreathing(player)) {
                flags |= FLAG_BREATHING;
            }
        }
        AttributeInstance instance = player.getAttribute(FragmentoDragaoRegistry.DRAGON_FLAGS);
        if (instance != null && instance.getBaseValue() != flags) {
            instance.setBaseValue(flags);
        }
    }
}
