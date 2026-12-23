package com.example.fpvdrone.client;

import com.example.fpvdrone.DroneEntity;
import com.example.fpvdrone.DroneMod;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.item.ItemRenderer;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

public class DroneRenderer extends EntityRenderer<DroneEntity> {
    private final ItemRenderer items;

    public DroneRenderer(EntityRendererFactory.Context ctx) {
        super(ctx);
        items = ctx.getItemRenderer();
    }

    @Override
    public void render(DroneEntity e, float yaw, float delta, MatrixStack m, VertexConsumerProvider v, int light) {
        m.push();
        m.translate(0, 0.15, 0);
        m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-yaw));
        m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(90)); // кладём плашмя
        m.scale(1.4f, 1.4f, 1.4f);
        items.renderItem(new ItemStack(DroneMod.DRONE), ModelTransformationMode.FIXED, light,
                OverlayTexture.DEFAULT_UV, m, v, e.getWorld(), e.getId());
        m.pop();
        super.render(e, yaw, delta, m, v, light);
    }

    @Override
    public Identifier getTexture(DroneEntity e) { return PlayerScreenHandler.BLOCK_ATLAS_TEXTURE; }
}
