package com.drigohhh.megusmporigins.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.item.monarca.SpectralOrbItem;
import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

// Ícone do Orbe Espectral: aparece como o ovo de spawn do mob guardado (zumbi → ovo de zumbi), com o brilho de
// encantamento que o orbe já tem. O modelo do orbe só troca de cara na hora de desenhar; o item continua o mesmo.
// Mob sem ovo de spawn (gigante, illusioner, mobs de mods sem ovo): fica o ícone padrão do orbe.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class SpectralOrbIcon {
    // Um ItemStack de cada ovo, criado uma vez, só para pedir o modelo e as cores do ovo
    private static final Map<SpawnEggItem, ItemStack> EGG_STACKS = new HashMap<>();

    private SpectralOrbIcon() {}

    @Nullable
    private static ItemStack eggFor(ItemStack orb) {
        EntityType<?> type = SpectralOrbItem.beastType(orb);
        SpawnEggItem egg = type == null ? null : SpawnEggItem.byId(type);
        return egg == null ? null : EGG_STACKS.computeIfAbsent(egg, ItemStack::new);
    }

    // Troca o modelo do orbe por um que, item a item, devolve o modelo do ovo do mob guardado
    @SubscribeEvent
    public static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
        ModelResourceLocation location = ModelResourceLocation.inventory(
                ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "spectral_orb"));
        event.getModels().computeIfPresent(location, (key, original) -> new BakedModelWrapper<>(original) {
            private final ItemOverrides overrides = new ItemOverrides() {
                @Override
                public BakedModel resolve(BakedModel model, ItemStack stack, @Nullable ClientLevel level,
                                          @Nullable LivingEntity entity, int seed) {
                    ItemStack egg = eggFor(stack);
                    return egg == null
                            ? original
                            : Minecraft.getInstance().getItemRenderer().getModel(egg, level, entity, seed);
                }
            };

            @Override
            public ItemOverrides getOverrides() {
                return this.overrides;
            }
        });
    }

    // Os ovos vanilla são um molde cinza pintado com as duas cores do mob; o orbe pega as cores do próprio ovo
    @SubscribeEvent
    public static void onRegisterItemColors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, tintIndex) -> {
            ItemStack egg = eggFor(stack);
            return egg == null ? -1 : Minecraft.getInstance().getItemColors().getColor(egg, tintIndex);
        }, MonarcaRegistry.SPECTRAL_ORB.get());
    }
}
