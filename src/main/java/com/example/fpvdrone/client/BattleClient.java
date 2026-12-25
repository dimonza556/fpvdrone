package com.example.fpvdrone.client;

import com.example.fpvdrone.Battle;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

public class BattleClient {
    public static int team = 1, red, blue, money;
    public static boolean active, canBuy;
    private static String info = "";

    static void init() {
        KeyBinding shop = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.fpvdrone.shop", GLFW.GLFW_KEY_B, "key.categories.gameplay"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (shop.wasPressed()) {
                if (active && canBuy) client.setScreen(new ShopScreen());
                else if (client.player != null) client.player.sendMessage(Text.literal("Магазин сейчас закрыт"), true);
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(Battle.STATE, (client, handler, buf, sender) -> {
            int t = buf.readInt();
            boolean a = buf.readBoolean();
            int r = buf.readInt(), b = buf.readInt();
            String i = buf.readString();
            int m = buf.readInt();
            boolean c = buf.readBoolean();
            client.execute(() -> {
                team = t;
                active = a;
                red = r;
                blue = b;
                info = i;
                money = m;
                canBuy = c;
            });
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
            team = 1;
            active = false;
        }));
        HudRenderCallback.EVENT.register((ctx, delta) -> {
            if (!active) return;
            var font = MinecraftClient.getInstance().textRenderer;
            int mid = ctx.getScaledWindowWidth() / 2;
            ctx.drawCenteredTextWithShadow(font, "КРАСНЫЕ " + red + "  :  " + blue + " СИНИЕ", mid, 22, 0xFFFFFF);
            ctx.drawCenteredTextWithShadow(font, info, mid, 33, 0xFFE060);
            ctx.drawTextWithShadow(font, "$" + money + (canBuy ? "  [B] магазин" : ""), 6, 6, 0x55FF55);
        });
    }
}
