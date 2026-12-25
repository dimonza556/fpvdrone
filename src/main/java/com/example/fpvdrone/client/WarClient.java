package com.example.fpvdrone.client;

import com.example.fpvdrone.War;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.util.TypedActionResult;

public class WarClient {
    static void init() {
        KillFeedHud.init();
        BattleClient.init();
        CombatClient.init();
        VehicleClient.init();
        EntityRendererRegistry.register(War.MISSILE_ENTITY,
                net.minecraft.client.render.entity.FlyingItemEntityRenderer::new);
        BlockRenderLayerMap.INSTANCE.putBlock(War.WIRE_BLOCK, RenderLayer.getCutout());
        EntityRendererRegistry.register(War.SOLDIER, SoldierRenderer::new);
        EntityRendererRegistry.register(War.TARGET, TargetRenderer::new);
        EntityRendererRegistry.register(War.GRENADE_ENTITY,
                net.minecraft.client.render.entity.FlyingItemEntityRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback.EVENT.register((ctx, delta) -> {
            var mc = MinecraftClient.getInstance();
            var eye = mc.getCameraEntity(); // с дрона считаем вокруг дрона
            if (eye == null || mc.world == null) return;
            var box = eye.getBoundingBox().expand(64);
            int n = mc.world.getEntitiesByClass(com.example.fpvdrone.SoldierEntity.class, box,
                    e -> e.side() != BattleClient.team && e.isAlive()).size()
                    + mc.world.getEntitiesByClass(net.minecraft.entity.mob.HostileEntity.class, box,
                    e -> e.isAlive()).size();
            if (n == 0 && DroneClient.drone == null) return;
            String text = "Враги рядом: " + n;
            ctx.drawTextWithShadow(mc.textRenderer, text,
                    ctx.getScaledWindowWidth() - mc.textRenderer.getWidth(text) - 6, 24,
                    n > 0 ? 0xFF5555 : 0x55FF55);
        });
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
