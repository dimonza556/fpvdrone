package com.example.fpvdrone.client;

import com.example.fpvdrone.Battle;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

public class ShopScreen extends Screen {
    public ShopScreen() { super(Text.literal("Магазин")); }

    @Override
    protected void init() {
        for (int i = 0; i < Battle.SHOP.length; i++) {
            int id = i;
            addDrawableChild(ButtonWidget.builder(Text.literal(Battle.SHOP[i] + " — $" + Battle.PRICES[i]), b -> {
                var out = PacketByteBufs.create();
                out.writeInt(id);
                ClientPlayNetworking.send(Battle.BUY, out);
            }).dimensions(width / 2 - 155 + i % 2 * 160, 40 + i / 2 * 22, 150, 20).build());
        }
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        renderBackground(ctx);
        ctx.drawCenteredTextWithShadow(textRenderer, "Деньги: $" + BattleClient.money, width / 2, 20, 0x55FF55);
        super.render(ctx, mx, my, delta);
    }

    @Override
    public boolean shouldPause() { return false; }
}
