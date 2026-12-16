package com.drigohhh.megusmporigins.particula.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.item.particula.AlcatraoItem;
import com.drigohhh.megusmporigins.particula.AlcatraoData;
import com.drigohhh.megusmporigins.particula.TarCoat;
import com.drigohhh.megusmporigins.particula.TarWeapons;
import com.drigohhh.megusmporigins.registry.particula.ParticulaRegistry;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// A arma pichada (TarWeapons) aparece escurecida em qualquer lugar (mão, inventário, chão, moldura), ainda dando para ver
// o desenho dela, e a descrição mostra quanto tempo de piche falta. O modelo de cada item com dano de ataque ganha uma
// camada por fora que, só para um item com piche, troca o modelo por uma cópia com a cor dos vértices escurecida. Item
// sem piche usa o modelo de sempre. Itens desenhados por código (tridente, escudo, ferramentas do Create...) ficam de
// fora: o desenho deles não passa pelo modelo.
// O Alcatrão (O Senhor da Praia dos Mortos) mostra na descrição e numa barrinha no ícone quanto falta para secar.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class TarItemModels {
    private static final float BRIGHTNESS = 0.3f;

    private TarItemModels() {}

    @SubscribeEvent
    public static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
        Map<ModelResourceLocation, BakedModel> models = event.getModels();
        for (Item item : BuiltInRegistries.ITEM) {
            boolean weapon;
            try {
                weapon = TarWeapons.canCoat(new ItemStack(item));
            } catch (RuntimeException e) {
                weapon = false;
            }
            if (!weapon) {
                continue;
            }
            ModelResourceLocation location = ModelResourceLocation.inventory(BuiltInRegistries.ITEM.getKey(item));
            models.computeIfPresent(location, (key, original) -> original.isCustomRenderer() ? original : new Selector(original));
        }
    }

    private static boolean isTarred(ItemStack stack, @Nullable ClientLevel level) {
        TarCoat coat = stack.get(ParticulaRegistry.TAR_COAT.get());
        if (coat == null) {
            return false;
        }
        ClientLevel world = level != null ? level : Minecraft.getInstance().level;
        return world != null && coat.activeAt(world.getGameTime());
    }

    // A descrição: quanto falta para o piche (ou o Alcatrão) secar
    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        ClientLevel level = Minecraft.getInstance().level;
        AlcatraoData alcatrao = AlcatraoItem.data(stack);
        if (alcatrao != null && level != null && !alcatrao.driedAt(level.getGameTime())) {
            double seconds = (alcatrao.expiresAt() - level.getGameTime()) / 20.0;
            event.getToolTip().add(Math.min(1, event.getToolTip().size()), Component.literal(
                    String.format(Locale.forLanguageTag("pt-BR"), "Seca em %.1fs", seconds)).withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        TarCoat coat = stack.get(ParticulaRegistry.TAR_COAT.get());
        if (coat == null || level == null || !coat.activeAt(level.getGameTime())) {
            return;
        }
        long seconds = (coat.expiresAt() - level.getGameTime() + 19) / 20;
        String text = "Piche: " + seconds + "s" + (coat.level() >= 2 ? " (os golpes murcham)" : "");
        List<Component> tooltip = event.getToolTip();
        tooltip.add(Math.min(1, tooltip.size()), Component.literal(text).withStyle(ChatFormatting.DARK_GRAY));
    }

    // O Alcatrão mostra no ícone, como a barra de durabilidade, quanto falta para secar
    @SubscribeEvent
    public static void onRegisterDecorations(RegisterItemDecorationsEvent event) {
        event.register(ParticulaRegistry.ALCATRAO.get(), (graphics, font, stack, x, y) -> {
            AlcatraoData data = AlcatraoItem.data(stack);
            ClientLevel level = Minecraft.getInstance().level;
            if (data == null || level == null || data.lifetime() <= 0) {
                return false;
            }
            float left = Math.clamp((data.expiresAt() - level.getGameTime()) / (float) data.lifetime(), 0.0f, 1.0f);
            int width = Math.round(13 * left);
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 200);
            graphics.fill(x + 2, y + 13, x + 15, y + 15, 0xFF000000);
            graphics.fill(x + 2, y + 13, x + 2 + width, y + 14, 0xFF7A5C9E);
            graphics.pose().popPose();
            return false;
        });
    }

    // A camada por fora do modelo do item: escolhe entre o modelo de sempre e o escurecido
    private static final class Selector extends BakedModelWrapper<BakedModel> {
        // Os escurecidos de cada modelo (o próprio e os que ele resolve), feitos uma vez; somem junto com esta camada
        // quando os modelos são recarregados
        private final Map<BakedModel, Darkened> darkened = new IdentityHashMap<>();
        private final ItemOverrides overrides = new ItemOverrides() {
            @Nullable
            @Override
            public BakedModel resolve(BakedModel model, ItemStack stack, @Nullable ClientLevel level,
                                      @Nullable LivingEntity entity, int seed) {
                BakedModel resolved = originalModel.getOverrides().resolve(originalModel, stack, level, entity, seed);
                return resolved != null && isTarred(stack, level) ? dark(resolved) : resolved;
            }
        };

        Selector(BakedModel original) {
            super(original);
        }

        @Override
        public ItemOverrides getOverrides() {
            return overrides;
        }

        BakedModel dark(BakedModel model) {
            if (model instanceof Darkened) {
                return model;
            }
            return darkened.computeIfAbsent(model, original -> new Darkened(original, this));
        }
    }

    // O mesmo modelo, com a cor dos vértices escurecida
    private static final class Darkened extends BakedModelWrapper<BakedModel> {
        private record Key(@Nullable Direction side, @Nullable RenderType type) {}

        private final Selector owner;
        private final Map<Key, List<BakedQuad>> quads = new HashMap<>();

        Darkened(BakedModel original, Selector owner) {
            super(original);
            this.owner = owner;
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand) {
            return quads.computeIfAbsent(new Key(side, null), key -> darken(originalModel.getQuads(state, side, rand)));
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand,
                                        ModelData data, @Nullable RenderType renderType) {
            return quads.computeIfAbsent(new Key(side, renderType),
                    key -> darken(originalModel.getQuads(state, side, rand, data, renderType)));
        }

        // O NeoForge desenha os "passes" do modelo e o modelo transformado para a mão/chão: os dois também escurecidos
        @Override
        public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) {
            List<BakedModel> passes = originalModel.getRenderPasses(stack, fabulous);
            List<BakedModel> dark = new ArrayList<>(passes.size());
            for (BakedModel pass : passes) {
                dark.add(pass == originalModel ? this : owner.dark(pass));
            }
            return dark;
        }

        @Override
        public BakedModel applyTransform(ItemDisplayContext context, PoseStack poseStack, boolean applyLeftHandTransform) {
            BakedModel transformed = originalModel.applyTransform(context, poseStack, applyLeftHandTransform);
            return transformed == originalModel ? this : owner.dark(transformed);
        }
    }

    private static List<BakedQuad> darken(List<BakedQuad> quads) {
        List<BakedQuad> dark = new ArrayList<>(quads.size());
        for (BakedQuad quad : quads) {
            dark.add(darken(quad));
        }
        return dark;
    }

    private static BakedQuad darken(BakedQuad quad) {
        int[] vertices = quad.getVertices().clone();
        int stride = DefaultVertexFormat.BLOCK.getVertexSize() / 4;
        int color = DefaultVertexFormat.BLOCK.getOffset(VertexFormatElement.COLOR) / 4;
        for (int i = color; i < vertices.length; i += stride) {
            vertices[i] = scale(vertices[i]);
        }
        return new BakedQuad(vertices, quad.getTintIndex(), quad.getDirection(), quad.getSprite(), quad.isShade(),
                quad.hasAmbientOcclusion());
    }

    // A cor guardada no vértice (um byte por canal): os três canais de cor escurecem, o alfa fica
    private static int scale(int packed) {
        int alpha = packed & 0xFF000000;
        int c0 = (int) ((packed & 0xFF) * BRIGHTNESS);
        int c1 = (int) (((packed >> 8) & 0xFF) * BRIGHTNESS);
        int c2 = (int) (((packed >> 16) & 0xFF) * BRIGHTNESS);
        return alpha | (c2 << 16) | (c1 << 8) | c0;
    }
}
