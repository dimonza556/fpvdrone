package com.example.fpvdrone.client;

import com.example.fpvdrone.TargetEntity;
import com.example.fpvdrone.Vehicles;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;

// Управление оружием техники и тепловизор дрона-разведчика
public class VehicleClient {
    static void init() {
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            var p = client.player;
            if (p == null || !(p.getVehicle() instanceof TargetEntity) || client.currentScreen != null) return;
            boolean main = client.options.attackKey.isPressed(), mg = client.options.useKey.isPressed();
            if (!main && !mg) return;
            var out = PacketByteBufs.create();
            out.writeBoolean(main);
            out.writeBoolean(mg);
            ClientPlayNetworking.send(Vehicles.FIRE, out);
        });
        HudRenderCallback.EVENT.register((ctx, delta) -> {
            var mc = MinecraftClient.getInstance();
            if (mc.player == null) return;
            if (DroneClient.drone != null && DroneClient.drone.kind() == 3) {
                ctx.fill(0, 0, ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight(), 0x50081838);
                ctx.drawTextWithShadow(mc.textRenderer, "ТЕПЛОВИЗОР", 6, 18, 0xFFA030);
            }
            if (mc.player.getVehicle() instanceof TargetEntity t) ctx.drawCenteredTextWithShadow(mc.textRenderer,
                    t.def().name() + ": W/S ехать, A/D поворот, ЛКМ орудие, ПКМ пулемёт, Shift выйти",
                    ctx.getScaledWindowWidth() / 2, ctx.getScaledWindowHeight() - 62, 0xFFFFFF);
        });
    }
}
