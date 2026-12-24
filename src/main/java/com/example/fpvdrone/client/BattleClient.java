package com.example.fpvdrone.client;

import com.example.fpvdrone.Battle;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;

public class BattleClient {
    public static int team = 1, red, blue;
    public static boolean active;

    static void init() {
        ClientPlayNetworking.registerGlobalReceiver(Battle.STATE, (client, handler, buf, sender) -> {
            int t = buf.readInt();
            boolean a = buf.readBoolean();
            int r = buf.readInt(), b = buf.readInt();
            client.execute(() -> {
                team = t;
                active = a;
                red = r;
                blue = b;
            });
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
            team = 1;
            active = false;
        }));
        HudRenderCallback.EVENT.register((ctx, delta) -> {
            if (!active) return;
            var font = MinecraftClient.getInstance().textRenderer;
            String s = "КРАСНЫЕ " + red + "  :  " + blue + " СИНИЕ";
            ctx.drawCenteredTextWithShadow(font, s, ctx.getScaledWindowWidth() / 2, 22, 0xFFFFFF);
        });
    }
}
