package com.example.fpvdrone.client;

import com.example.fpvdrone.Defs;
import com.example.fpvdrone.DroneEntity;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

public class DroneRenderer extends EntityRenderer<DroneEntity> {
    public DroneRenderer(EntityRendererFactory.Context ctx) { super(ctx); }

    @Override
    public void render(DroneEntity e, float yaw, float delta, MatrixStack m, VertexConsumerProvider v, int light) {
        m.push();
        m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-yaw));
        float k = new float[]{1.1f, 0.9f, 1.6f, 1.15f, 2.6f, 1.7f}[e.kind()];
        m.scale(k, k, k);
        // цвет метки зависит от типа дрона
        Block accent = new Block[]{Blocks.YELLOW_CONCRETE, Blocks.ORANGE_CONCRETE,
                Blocks.BROWN_CONCRETE, Blocks.LIME_CONCRETE, Blocks.RED_CONCRETE, Blocks.PURPLE_CONCRETE}[e.kind()];
        for (Defs.Box b : Defs.DRONE)
            box(m, v, light, b.block() == Blocks.YELLOW_CONCRETE ? accent : b.block(),
                    b.x(), b.y(), b.z(), b.w(), b.h(), b.l());
        if (e.kind() == 2) box(m, v, light, Blocks.BARREL, 0, -0.08f, 0, 0.2f, 0.15f, 0.2f);
        if (e.kind() == 4) { // кумулятивный заряд под брюхом
            box(m, v, light, Blocks.GREEN_CONCRETE, 0, -0.04f, 0, 0.14f, 0.12f, 0.36f);
            box(m, v, light, Blocks.RED_CONCRETE, 0, -0.02f, 0.21f, 0.08f, 0.08f, 0.08f);
        }
        if (e.kind() == 5) for (int i = -1; i <= 1; i++) // гранаты под брюхом
            box(m, v, light, Blocks.GREEN_CONCRETE, i * 0.09f, -0.04f, 0, 0.07f, 0.09f, 0.07f);
        // винты
        float spin = (e.age + delta) * 97;
        for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2) {
            m.push();
            m.translate(sx * 0.27, 0.2, sz * 0.27);
            m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(spin * sx * sz));
            box(m, v, light, Blocks.BLACK_CONCRETE, 0, 0, 0, 0.34f, 0.008f, 0.035f);
            box(m, v, light, Blocks.GRAY_CONCRETE, 0, 0.005f, 0, 0.05f, 0.02f, 0.05f);
            m.pop();
        }
        m.pop();
        super.render(e, yaw, delta, m, v, light);
    }

    private static void box(MatrixStack m, VertexConsumerProvider v, int light, Block block,
                            float x, float y, float z, float w, float h, float l) {
        m.push();
        m.translate(x - w / 2, y, z - l / 2);
        m.scale(w, h, l);
        MinecraftClient.getInstance().getBlockRenderManager()
                .renderBlockAsEntity(block.getDefaultState(), m, v, light, OverlayTexture.DEFAULT_UV);
        m.pop();
    }

    @Override
    public Identifier getTexture(DroneEntity e) { return PlayerScreenHandler.BLOCK_ATLAS_TEXTURE; }
}
