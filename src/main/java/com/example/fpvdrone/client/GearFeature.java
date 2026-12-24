package com.example.fpvdrone.client;

import com.example.fpvdrone.SoldierEntity;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.util.math.MatrixStack;

// Снаряжение поверх тела. Размеры в пикселях модели, ось Y вниз, перед = -Z
public class GearFeature extends FeatureRenderer<SoldierEntity, BipedEntityModel<SoldierEntity>> {
    private MatrixStack m;
    private VertexConsumerProvider v;
    private int light;

    public GearFeature(FeatureRendererContext<SoldierEntity, BipedEntityModel<SoldierEntity>> ctx) { super(ctx); }

    @Override
    public void render(MatrixStack matrices, VertexConsumerProvider consumers, int l, SoldierEntity e,
                       float limbAngle, float limbDistance, float delta, float progress, float yaw, float pitch) {
        m = matrices;
        v = consumers;
        light = l;
        var model = getContextModel();
        Block vest = Blocks.GREEN_TERRACOTTA, dark = Blocks.GREEN_CONCRETE, black = Blocks.BLACK_CONCRETE;
        Block team = e.side() == 0 ? Blocks.RED_CONCRETE : Blocks.BLUE_CONCRETE;
        int role = e.role();

        begin(model.head); // каска, ремешок, очки
        Block helmet = role == 2 ? Blocks.MOSS_BLOCK : dark;
        box(helmet, -4.6f, -9.4f, -4.6f, 9.2f, 3.4f, 9.2f);
        box(helmet, -3.6f, -10.2f, -3.6f, 7.2f, 0.8f, 7.2f);
        box(helmet, -4.6f, -6f, -1f, 0.6f, 3f, 5.6f);
        box(helmet, 4f, -6f, -1f, 0.6f, 3f, 5.6f);
        box(black, -3.5f, -7.4f, -5f, 7f, 1.4f, 0.5f);
        box(black, -4.3f, -3f, -2f, 0.3f, 3f, 0.6f);
        box(black, 4f, -3f, -2f, 0.3f, 3f, 0.6f);
        box(team, -4.7f, -7.4f, 0f, 0.2f, 1.2f, 2.5f);
        if (role == 2) box(Blocks.GREEN_WOOL, -4.8f, -6f, 3.5f, 9.6f, 7f, 1.3f);
        m.pop();

        begin(model.body); // бронежилет, подсумки, ремень, рюкзак
        box(vest, -4.4f, 0.5f, -3f, 8.8f, 8.5f, 1f);
        box(vest, -4.4f, 0.5f, 2f, 8.8f, 8.5f, 1f);
        for (int i = 0; i < 3; i++) box(dark, -4f + i * 2.8f, 5.5f, -4f, 2.4f, 3f, 1f);
        box(black, -4.3f, 10.4f, -2.4f, 8.6f, 1.2f, 4.8f);
        box(black, 2f, 1.5f, -3.7f, 1.6f, 2.6f, 0.7f); // рация
        box(black, 3f, -2f, -3.4f, 0.3f, 3.5f, 0.3f);
        box(dark, -3.2f, 1.5f, 3f, 6.4f, 7.5f, 3f);
        box(vest, -2.4f, 4.5f, 6f, 4.8f, 3.5f, 0.8f);
        if (role == 1) for (int i = 0; i < 8; i++) box(Blocks.GOLD_BLOCK, -4f + i, 1f + i, -3.6f, 0.7f, 1.6f, 0.6f);
        if (role == 3) box(dark, -5f, -1f, 6f, 2.4f, 13f, 2.4f); // труба гранатомёта
        if (role == 4) {
            box(Blocks.WHITE_CONCRETE, -2.2f, 2.2f, 6f, 4.4f, 4.4f, 0.9f);
            box(Blocks.RED_CONCRETE, -0.6f, 2.7f, 6.9f, 1.2f, 3.4f, 0.2f);
            box(Blocks.RED_CONCRETE, -1.7f, 3.8f, 6.9f, 3.4f, 1.2f, 0.2f);
        }
        m.pop();

        for (ModelPart arm : new ModelPart[]{model.rightArm, model.leftArm}) { // повязка и перчатки
            float x = arm == model.rightArm ? -3.3f : -1.3f;
            begin(arm);
            box(team, x, 0.5f, -2.3f, 4.6f, 1.6f, 4.6f);
            box(black, x, 7.8f, -2.3f, 4.6f, 2.4f, 4.6f);
            m.pop();
        }
        for (ModelPart leg : new ModelPart[]{model.rightLeg, model.leftLeg}) { // наколенники и ботинки
            begin(leg);
            box(black, -1.8f, 4.8f, -2.8f, 3.6f, 2.6f, 0.9f);
            box(black, -2.3f, 9f, -2.6f, 4.6f, 3.2f, 5f);
            m.pop();
        }
    }

    private void begin(ModelPart part) {
        m.push();
        part.rotate(m);
    }

    private void box(Block block, float x, float y, float z, float w, float h, float l) {
        m.push();
        m.translate(x / 16, y / 16, z / 16);
        m.scale(w / 16, h / 16, l / 16);
        MinecraftClient.getInstance().getBlockRenderManager()
                .renderBlockAsEntity(block.getDefaultState(), m, v, light, OverlayTexture.DEFAULT_UV);
        m.pop();
    }
}
