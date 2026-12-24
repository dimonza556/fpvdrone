package com.example.fpvdrone.client;

import com.example.fpvdrone.DroneMod;
import com.example.fpvdrone.SoldierEntity;
import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.util.Identifier;

public class SoldierRenderer extends BipedEntityRenderer<SoldierEntity, BipedEntityModel<SoldierEntity>> {
    public SoldierRenderer(EntityRendererFactory.Context ctx) {
        super(ctx, new BipedEntityModel<>(ctx.getPart(EntityModelLayers.ZOMBIE)), 0.5f);
        addFeature(new GearFeature(this));
    }

    @Override
    public Identifier getTexture(SoldierEntity e) {
        return DroneMod.id("textures/entity/soldier" + e.side() + ".png");
    }
}
