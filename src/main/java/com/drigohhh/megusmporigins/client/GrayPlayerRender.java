package com.drigohhh.megusmporigins.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Um jogador inteiro em preto e branco (a skin, a capa, a armadura, um modelo do CPM), para todos e sem shader: ele é
// desenhado de novo (TintedPlayerRender) com cada textura trocada pela cópia cinza dela (RecoloredTextures), no mesmo tipo
// de desenho. Mudar só a cor dos vértices não bastaria: ela multiplica a da textura, e não tira a cor.
// O que vem de um atlas (o item na mão, os enfeites da armadura) e o brilho de encantamento não têm cópia cinza: não são
// desenhados enquanto isso.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class GrayPlayerRender {
    // O nome e a textura de um RenderType só saem pelo texto dele (os campos são fechados, e não mudam depois de criado)
    private static final Pattern NAME = Pattern.compile("^RenderType\\[([a-z0-9_]+):");
    private static final Pattern TEXTURE = Pattern.compile("texture\\[Optional\\[([a-z0-9_.-]+:[a-z0-9_./-]+)]\\(blur=");
    private static final Map<String, Function<ResourceLocation, RenderType>> SAME_TYPE = Map.of(
            "entity_solid", RenderType::entitySolid,
            "entity_cutout", RenderType::entityCutout,
            "entity_cutout_no_cull", RenderType::entityCutoutNoCull,
            "entity_cutout_no_cull_z_offset", RenderType::entityCutoutNoCullZOffset,
            "entity_smooth_cutout", RenderType::entitySmoothCutout,
            "entity_translucent_cull", RenderType::entityTranslucentCull,
            "armor_cutout_no_cull", RenderType::armorCutoutNoCull);

    // Um contraste um pouco maior que o da skin, como uma foto antiga
    private static final float CONTRAST = 1.15f;

    private static final Map<ResourceLocation, ResourceLocation> GRAY = new HashMap<>();
    // O tipo de desenho → o mesmo com a textura cinza (HIDDEN: não desenha)
    private static final Map<RenderType, RenderType> TYPES = new HashMap<>();
    private static final RenderType HIDDEN = RenderType.lines();

    private GrayPlayerRender() {}

    public static void redraw(RenderPlayerEvent.Pre event) {
        // Parado de verdade: sem o balanço de respirar dos braços, e sem o vermelho do último golpe
        Player player = event.getEntity();
        int ticks = player.tickCount;
        int hurt = player.hurtTime;
        player.tickCount = 0;
        player.hurtTime = 0;
        try {
            TintedPlayerRender.redraw(event, source -> type -> {
                RenderType gray = grayType(type);
                return gray == HIDDEN ? Nothing.INSTANCE : source.getBuffer(gray);
            });
        } finally {
            player.tickCount = ticks;
            player.hurtTime = hurt;
        }
    }

    private static RenderType grayType(RenderType type) {
        RenderType known = TYPES.get(type);
        if (known != null) {
            return known;
        }
        Matcher texture = TEXTURE.matcher(type.toString());
        // Sem textura, ou a letra do nome em cima da cabeça: fica como está
        if (!texture.find()) {
            return type;
        }
        boolean body = type.format() == DefaultVertexFormat.NEW_ENTITY && type.mode() == VertexFormat.Mode.QUADS;
        RenderType gray;
        if (texture.group(1).contains("/atlas/") || texture.group(1).contains("enchanted_glint")) {
            gray = HIDDEN;
        } else if (!body) {
            return type;
        } else {
            ResourceLocation copy = grayTexture(ResourceLocation.parse(texture.group(1)));
            if (copy == null) {
                return type;
            }
            Matcher name = NAME.matcher(type.toString());
            gray = SAME_TYPE.getOrDefault(name.find() ? name.group(1) : "", RenderType::entityTranslucent).apply(copy);
        }
        TYPES.put(type, gray);
        return gray;
    }

    private static ResourceLocation grayTexture(ResourceLocation source) {
        ResourceLocation gray = GRAY.get(source);
        if (gray == null) {
            gray = RecoloredTextures.copy(source, MeguSMPOrigins.id("gray/" + source.getNamespace() + "/" + source.getPath()),
                    (light, x, y) -> {
                        int level = Math.clamp(Math.round(((light - 0.5f) * CONTRAST + 0.5f) * 255.0f), 0, 255);
                        return level << 16 | level << 8 | level;
                    });
            if (gray != null) {
                GRAY.put(source, gray);
            }
        }
        return gray;
    }

    // As cópias são feitas de novo no próximo mundo: a skin de alguém pode ter mudado
    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        TYPES.clear();
        GRAY.values().forEach(Minecraft.getInstance().getTextureManager()::release);
        GRAY.clear();
    }

    private enum Nothing implements VertexConsumer {
        INSTANCE;

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }
}
