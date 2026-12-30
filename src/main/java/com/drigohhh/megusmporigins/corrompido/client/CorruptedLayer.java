package com.drigohhh.megusmporigins.corrompido.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.corrompido.Corrupted;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;

// O visual dos Corrompidos, uma camada a mais no desenho do jogador (como a forma dracônica, DragonFormLayer), visto
// por todos (os atributos são sincronizados). Cresce com a Barra de Corrupção (Corrupted.corruption: 0 logo depois de
// comer, 1 no degrau injogável):
// - rachaduras bem finas e escuras na pele (as peças da camada de fora da skin com a textura de rachaduras, em 4x a
//   resolução da skin: cada traço tem 1/4 de pixel), em 4 estágios cada vez mais tomados, com um brilho roxo fraco no
//   escuro (segunda passada com RenderType.eyes);
// - dois chifres de cristal na cabeça: pontinhas logo depois de comer, crescendo devagar até o tamanho todo;
// - a auréola: um anel de blocos de cristal sobre a cabeça, girando devagar, que vai inclinando, rachando (pedaços
//   tremem e afundam, e depois somem) e subindo conforme os chifres crescem, para não atravessá-los.
// Com um modelo do CPM (CpmModels), as rachaduras e os chifres ficariam no lugar errado: só a auréola aparece, presa ao
// topo da hitbox em vez da cabeça. A armadura cobre as rachaduras; os chifres e a auréola ficam por fora.
public class CorruptedLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final ResourceLocation[] CRACKS = new ResourceLocation[4];
    private static final ResourceLocation[] CRACKS_GLOW = new ResourceLocation[4];
    private static final ResourceLocation CRYSTAL = texture("crystal");

    static {
        for (int i = 0; i < CRACKS.length; i++) {
            CRACKS[i] = texture("cracks_" + i);
            CRACKS_GLOW[i] = texture("cracks_glow_" + i);
        }
    }

    // Um chifre: a posição na cabeça (pixels do modelo; y para baixo, +z para trás) e a inclinação (graus; o chifre
    // aponta para cima antes dela)
    private record Horn(float x, float y, float z, float xRot, float yRot, float zRot) {}

    // Para fora e para trás
    private static final Horn[] HORNS = {
            new Horn(-2.5f, -7.6f, 0.5f, -25, 0, -30),
            new Horn(2.5f, -7.6f, 0.5f, -25, 0, 30),
    };
    private static final float HORN_SIZE = 1.2f;

    // A auréola: 20 blocos em anel, a 4,5 pixels do centro
    private static final int HALO_SEGMENTS = 20;
    private static final float HALO_RADIUS = 4.5f;
    // Acima da cabeça (pixels acima do topo dela) ou da hitbox (blocos)
    private static final float HALO_ABOVE_HEAD = 3.0f;
    // Quanto a auréola sobe (pixels) com os chifres no tamanho todo
    private static final float HALO_HORN_LIFT = 3.0f;
    private static final float HALO_ABOVE_HITBOX = 0.2f;
    // O desenho do jogador é encolhido para 0.9375 e descido 1.501 blocos (LivingEntityRenderer, PlayerRenderer)
    private static final float PLAYER_SCALE = 0.9375f;
    private static final float MODEL_OFFSET = 1.501f;
    // A partir de quanta corrupção a auréola começa a rachar, e quanto dela some no fim
    private static final float HALO_CRACK_START = 0.35f;
    private static final float HALO_MAX_MISSING = 0.45f;
    // Um número fixo (de 0 a 1) para cada bloco: a ordem em que racham
    private static final float[] SEGMENT_ORDER = new float[HALO_SEGMENTS];

    static {
        for (int i = 0; i < HALO_SEGMENTS; i++) {
            SEGMENT_ORDER[i] = Mth.frac(Mth.sin(i * 12.9898f) * 43758.5453f);
        }
    }

    private final ModelPart horn;
    private final ModelPart halo;
    private final ModelPart[] segments = new ModelPart[HALO_SEGMENTS];

    public CorruptedLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
        ModelPart root = createLayer().bakeRoot();
        this.horn = root.getChild("horn");
        this.halo = root.getChild("halo");
        for (int i = 0; i < HALO_SEGMENTS; i++) {
            segments[i] = halo.getChild("segment" + i);
        }
    }

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "textures/entity/corrompido/" + name + ".png");
    }

    private static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        // O chifre aponta para cima (-y): a base (um pouco enterrada na cabeça) e a ponta
        root.addOrReplaceChild("horn", CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-1.0f, -3.0f, -1.0f, 2.0f, 3.5f, 2.0f)
                        .texOffs(0, 6).addBox(-0.5f, -5.0f, -0.5f, 1.0f, 2.0f, 1.0f),
                PartPose.ZERO);
        // O anel, deitado: cada bloco fica de lado na borda, um pouco mais comprido que o espaço até o próximo para
        // fechar sem frestas
        PartDefinition halo = root.addOrReplaceChild("halo", CubeListBuilder.create(), PartPose.ZERO);
        float length = Mth.TWO_PI * HALO_RADIUS / HALO_SEGMENTS + 0.25f;
        for (int i = 0; i < HALO_SEGMENTS; i++) {
            float angle = i * Mth.TWO_PI / HALO_SEGMENTS;
            halo.addOrReplaceChild("segment" + i, CubeListBuilder.create()
                            .texOffs(0, 10).addBox(-0.5f, -0.45f, -length / 2, 1.0f, 0.9f, length),
                    PartPose.offsetAndRotation(Mth.cos(angle) * HALO_RADIUS, 0.0f, Mth.sin(angle) * HALO_RADIUS,
                            0.0f, -angle, 0.0f));
        }
        return LayerDefinition.create(mesh, 16, 16);
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                       float netHeadYaw, float headPitch) {
        if (!Corrupted.isCorrupted(player) || player.isInvisible() || player.isSpectator()) {
            return;
        }
        float corruption = Corrupted.corruption(player);
        int overlay = LivingEntityRenderer.getOverlayCoords(player, 0.0f);
        boolean cpm = CpmModels.usesModel(player);
        PlayerModel<AbstractClientPlayer> model = getParentModel();
        // Cada VertexConsumer é preenchido antes de pedir o próximo (pedir outro fecha o anterior)
        if (!cpm) {
            int stage = Math.min(CRACKS.length - 1, (int) (corruption * CRACKS.length));
            renderCracks(poseStack, buffer.getBuffer(RenderType.entityTranslucent(CRACKS[stage])), model, packedLight,
                    overlay, -1);
            renderCracks(poseStack, buffer.getBuffer(RenderType.eyes(CRACKS_GLOW[stage])), model,
                    LightTexture.FULL_BRIGHT, overlay, glow(0.15f + 0.45f * corruption));
        }
        VertexConsumer crystal = buffer.getBuffer(RenderType.entityCutoutNoCull(CRYSTAL));
        if (!cpm) {
            renderHorns(poseStack, crystal, model, corruption, packedLight, overlay);
        }
        renderHalo(poseStack, crystal, model, player, cpm, corruption, ageInTicks, packedLight, overlay);
    }

    // Cor cinza do brilho (o RenderType.eyes soma a cor: mais escuro = brilho mais fraco)
    private static int glow(float strength) {
        int c = Mth.clamp((int) (strength * 255), 0, 255);
        return FastColor.ARGB32.color(255, c, c, c);
    }

    // As rachaduras usam as peças da camada de fora da skin (já na pose deste quadro), como as escamas da forma
    // dracônica; aparecem mesmo com essas camadas desligadas nas opções de skin
    private static void renderCracks(PoseStack poseStack, VertexConsumer consumer, PlayerModel<AbstractClientPlayer> model,
                                     int light, int overlay, int color) {
        ModelPart[] parts = {model.hat, model.jacket, model.leftSleeve, model.rightSleeve, model.leftPants, model.rightPants};
        for (ModelPart part : parts) {
            boolean visible = part.visible;
            part.visible = true;
            part.render(poseStack, consumer, light, overlay, color);
            part.visible = visible;
        }
    }

    // Pontinhas (1/4 do tamanho) logo depois de comer, crescendo até o tamanho todo no degrau injogável
    private void renderHorns(PoseStack poseStack, VertexConsumer consumer, PlayerModel<AbstractClientPlayer> model,
                             float corruption, int light, int overlay) {
        float size = HORN_SIZE * (0.25f + 0.75f * hornGrowth(corruption));
        for (Horn h : HORNS) {
            poseStack.pushPose();
            model.head.translateAndRotate(poseStack);
            poseStack.translate(h.x() / 16.0f, h.y() / 16.0f, h.z() / 16.0f);
            poseStack.mulPose(new Quaternionf().rotationZYX(h.zRot() * Mth.DEG_TO_RAD, h.yRot() * Mth.DEG_TO_RAD,
                    h.xRot() * Mth.DEG_TO_RAD));
            poseStack.scale(size, size, size);
            horn.render(poseStack, consumer, light, overlay);
            poseStack.popPose();
        }
    }

    // De 0 (pontinhas) a 1 (tamanho todo), suave nas pontas
    private static float hornGrowth(float corruption) {
        return corruption * corruption * (3.0f - 2.0f * corruption);
    }

    // Presa à cabeça (sem CPM) ou ao topo da hitbox (com CPM), um pouco inclinada (mais com a corrupção) e girando devagar
    private void renderHalo(PoseStack poseStack, VertexConsumer consumer, PlayerModel<AbstractClientPlayer> model,
                            AbstractClientPlayer player, boolean cpm, float corruption, float age, int light,
                            int overlay) {
        poseStack.pushPose();
        if (cpm) {
            float height = player.getBbHeight() + HALO_ABOVE_HITBOX;
            poseStack.translate(0.0f, MODEL_OFFSET - height / PLAYER_SCALE, 0.0f);
        } else {
            model.head.translateAndRotate(poseStack);
            float above = HALO_ABOVE_HEAD + HALO_HORN_LIFT * hornGrowth(corruption);
            poseStack.translate(0.0f, (-8.0f - above) / 16.0f, 0.0f);
        }
        poseStack.mulPose(new Quaternionf().rotationXYZ((8.0f + 10.0f * corruption) * Mth.DEG_TO_RAD,
                age * 1.5f * Mth.DEG_TO_RAD, 0.0f));
        // Os blocos que já racharam somem; os que estão perto de rachar tremem e afundam um pouco
        float cracked = corruption <= HALO_CRACK_START ? 0.0f
                : (corruption - HALO_CRACK_START) / (1.0f - HALO_CRACK_START) * HALO_MAX_MISSING;
        for (int i = 0; i < HALO_SEGMENTS; i++) {
            ModelPart segment = segments[i];
            float order = SEGMENT_ORDER[i];
            segment.visible = order >= cracked;
            segment.y = cracked > 0.0f && order < cracked + 0.15f ? 0.4f + 0.3f * Mth.sin(age * 0.9f + i * 1.7f) : 0.0f;
        }
        halo.render(poseStack, consumer, light, overlay);
        poseStack.popPose();
    }
}
