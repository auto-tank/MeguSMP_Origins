package com.drigohhh.megusmporigins.minhoca.client;

import com.drigohhh.megusmporigins.entity.minhoca.InfernalWormEntity;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

// O corpo das duas minhocas da forma Infernal: a cabeça com as presas, quatro gomos e o ferrão, ondulando. É o mesmo para
// as duas; a média só é maior (InfernalWormRenderer).
public class InfernalWormModel extends HierarchicalModel<InfernalWormEntity> {
    private static final int SEGMENTS = 4;
    private static final float[] SIZE = {5.0f, 5.0f, 4.0f, 3.0f};
    private static final int[] TEX_U = {0, 20, 40, 0};
    private static final int[] TEX_V = {12, 12, 12, 22};

    private final ModelPart root;
    private final ModelPart head;
    private final ModelPart rightFang;
    private final ModelPart leftFang;
    private final ModelPart[] body = new ModelPart[SEGMENTS];

    public InfernalWormModel() {
        this.root = createLayer().bakeRoot();
        this.head = this.root.getChild("head");
        this.rightFang = this.head.getChild("right_fang");
        this.leftFang = this.head.getChild("left_fang");
        ModelPart part = this.root;
        for (int i = 0; i < SEGMENTS; i++) {
            part = part.getChild("body" + i);
            this.body[i] = part;
        }
    }

    // Em pixels do modelo: o chão fica em y 24, e a frente é -z
    private static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0)
                .addBox(-3.0f, -3.0f, -6.0f, 6.0f, 6.0f, 6.0f), PartPose.offset(0.0f, 19.5f, -4.0f));
        CubeListBuilder fang = CubeListBuilder.create().texOffs(24, 0).addBox(-0.5f, -0.5f, -3.0f, 1.0f, 1.0f, 3.0f);
        head.addOrReplaceChild("right_fang", fang, PartPose.offset(-2.2f, 1.6f, -5.6f));
        head.addOrReplaceChild("left_fang", fang, PartPose.offset(2.2f, 1.6f, -5.6f));
        PartDefinition parent = root;
        for (int i = 0; i < SEGMENTS; i++) {
            float size = SIZE[i];
            parent = parent.addOrReplaceChild("body" + i, CubeListBuilder.create().texOffs(TEX_U[i], TEX_V[i])
                            .addBox(-size / 2, -size / 2, 0.0f, size, size, 5.0f)
                            .texOffs(32, 0).addBox(-0.5f, -size / 2 - 1.5f, 1.0f, 1.0f, 1.5f, 3.0f),
                    i == 0 ? PartPose.offset(0.0f, 19.5f, -4.4f) : PartPose.offset(0.0f, 0.0f, 4.6f));
        }
        parent.addOrReplaceChild("sting", CubeListBuilder.create().texOffs(16, 22)
                .addBox(-0.5f, -0.5f, 0.0f, 1.0f, 1.0f, 4.0f), PartPose.offsetAndRotation(0.0f, 0.0f, 4.6f, 0.5f, 0.0f, 0.0f));
        return LayerDefinition.create(mesh, 64, 32);
    }

    @Override
    public ModelPart root() {
        return this.root;
    }

    @Override
    public void setupAnim(InfernalWormEntity worm, float limbSwing, float limbSwingAmount, float age, float netHeadYaw, float headPitch) {
        // Cada uma no seu compasso
        float time = (age + worm.getId() * 17) * (worm.isSmall() ? 0.42f : 0.28f);
        this.head.yRot = Mth.sin(time) * 0.16f;
        this.head.xRot = Mth.cos(time * 0.7f) * 0.08f;
        float bite = Mth.abs(Mth.sin(time * 0.6f)) * 0.5f;
        this.rightFang.yRot = -bite;
        this.leftFang.yRot = bite;
        for (int i = 0; i < SEGMENTS; i++) {
            this.body[i].yRot = Mth.sin(time - (i + 1) * 0.9f) * (i == 0 ? 0.18f : 0.32f);
            this.body[i].xRot = Mth.cos(time * 0.7f - i * 0.8f) * 0.1f;
        }
    }
}
