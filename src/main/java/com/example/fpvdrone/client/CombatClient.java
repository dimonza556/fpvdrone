package com.example.fpvdrone.client;

import com.example.fpvdrone.Combat;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import org.lwjgl.glfw.GLFW;

// Маркер попадания, стрелка «откуда стреляют», клавиша перезарядки
public class CombatClient {
    private static int hitTicks, hurtTicks, hitColor;
    private static double fromX, fromZ;

    static void init() {
        KeyBinding reload = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.fpvdrone.reload", GLFW.GLFW_KEY_G, "key.categories.gameplay"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (reload.wasPressed())
                if (client.player != null) ClientPlayNetworking.send(Combat.RELOAD, PacketByteBufs.create());
            if (hitTicks > 0) hitTicks--;
            if (hurtTicks > 0) hurtTicks--;
        });
        ClientPlayNetworking.registerGlobalReceiver(Combat.HIT, (client, handler, buf, sender) -> {
            boolean head = buf.readBoolean(), kill = buf.readBoolean();
            client.execute(() -> {
                hitTicks = kill ? 14 : 7;
                hitColor = kill ? 0xFFFF2020 : head ? 0xFFFFD020 : 0xFFFFFFFF;
            });
        });
        ClientPlayNetworking.registerGlobalReceiver(Combat.HURT, (client, handler, buf, sender) -> {
            double x = buf.readDouble(), z = buf.readDouble();
            client.execute(() -> {
                fromX = x;
                fromZ = z;
                hurtTicks = 30;
            });
        });
        HudRenderCallback.EVENT.register((ctx, delta) -> {
            var mc = MinecraftClient.getInstance();
            if (mc.player == null) return;
            int x = ctx.getScaledWindowWidth() / 2, y = ctx.getScaledWindowHeight() / 2;
            if (hitTicks > 0) for (int i = 4; i < 9; i++) for (int sx = -1; sx <= 1; sx += 2)
                for (int sy = -1; sy <= 1; sy += 2) ctx.fill(x + sx * i, y + sy * i, x + sx * i + 1, y + sy * i + 1, hitColor);
            if (hurtTicks > 0) {
                float angle = (float) Math.toDegrees(Math.atan2(-(fromX - mc.player.getX()), fromZ - mc.player.getZ()));
                var m = ctx.getMatrices();
                m.push();
                m.translate(x, y, 0);
                m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(MathHelper.wrapDegrees(angle - mc.player.getYaw())));
                for (int row = 0; row < 7; row++) ctx.fill(-row - 1, -52 + row, row + 1, -51 + row, 0xDDFF2020);
                m.pop();
            }
        });
    }
}
