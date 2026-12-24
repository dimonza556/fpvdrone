package com.example.fpvdrone.client;

import com.example.fpvdrone.Defs;
import com.example.fpvdrone.TargetEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

// Модели собраны из растянутых блоков
public class TargetRenderer extends EntityRenderer<TargetEntity> {
    public TargetRenderer(EntityRendererFactory.Context ctx) { super(ctx); }

    @Override
    public void render(TargetEntity e, float yaw, float delta, MatrixStack m, VertexConsumerProvider v, int light) {
        var blocks = MinecraftClient.getInstance().getBlockRenderManager();
        for (Defs.Box b : e.def().boxes()) {
            m.push();
            m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(b.turret() ? -e.aim() : -yaw));
            float s = Defs.scale(e.kind());
            m.scale(s, s, s);
            m.translate(b.x() - b.w() / 2, b.y(), b.z() - b.l() / 2);
            m.scale(b.w(), b.h(), b.l());
            blocks.renderBlockAsEntity(b.block().getDefaultState(), m, v, light, OverlayTexture.DEFAULT_UV);
            m.pop();
        }
        super.render(e, yaw, delta, m, v, light);
    }

    @Override
    public Identifier getTexture(TargetEntity e) { return PlayerScreenHandler.BLOCK_ATLAS_TEXTURE; }
}
