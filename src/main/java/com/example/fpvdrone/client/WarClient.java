package com.example.fpvdrone.client;

import com.example.fpvdrone.DroneMod;
import com.example.fpvdrone.SoldierEntity;
import com.example.fpvdrone.War;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;

public class WarClient {
    static void init() {
        BlockRenderLayerMap.INSTANCE.putBlock(War.WIRE_BLOCK, RenderLayer.getCutout());
        EntityRendererRegistry.register(War.SOLDIER, ctx -> new BipedEntityRenderer<SoldierEntity, BipedEntityModel<SoldierEntity>>(
                ctx, new BipedEntityModel<>(ctx.getPart(EntityModelLayers.ZOMBIE)), 0.5f) {
            @Override
            public Identifier getTexture(SoldierEntity e) {
                return DroneMod.id("textures/entity/soldier" + e.side() + ".png");
            }
        });
        EntityRendererRegistry.register(War.TARGET, TargetRenderer::new);
        UseItemCallback.EVENT.register((player, world, hand) -> {
            var stack = player.getStackInHand(hand);
            if (world.isClient && stack.isOf(War.TABLET)) {
                MinecraftClient.getInstance().setScreen(new PlanScreen());
                return TypedActionResult.success(stack);
            }
            return TypedActionResult.pass(stack);
        });
    }
}
