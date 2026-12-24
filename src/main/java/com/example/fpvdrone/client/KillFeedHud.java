package com.example.fpvdrone.client;

import com.example.fpvdrone.KillFeed;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.List;

public class KillFeedHud {
    private static final long LIFE = 6000;
    private record Line(Text text, boolean mine, long time) {}
    private static final List<Line> LINES = new ArrayList<>();
    private static int myKills;

    static void init() {
        ClientPlayNetworking.registerGlobalReceiver(KillFeed.ID, (client, handler, buf, sender) -> {
            Text killer = buf.readText();
            String weapon = buf.readString();
            Text victim = buf.readText();
            boolean mine = buf.readBoolean();
            client.execute(() -> {
                Text line = Text.empty().append(killer)
                        .append(Text.literal("  [" + weapon + "]  ").formatted(Formatting.WHITE))
                        .append(victim);
                LINES.add(new Line(line, mine, System.currentTimeMillis()));
                if (LINES.size() > 6) LINES.remove(0);
                if (mine && client.player != null) {
                    myKills++;
                    client.player.playSound(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 0.7f);
                }
            });
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
            LINES.clear();
            myKills = 0;
        }));
        HudRenderCallback.EVENT.register((ctx, delta) -> {
            var font = MinecraftClient.getInstance().textRenderer;
            long now = System.currentTimeMillis();
            LINES.removeIf(l -> now - l.time > LIFE);
            int y = 58;
            for (Line l : LINES) {
                // последнюю секунду строка тает
                int alpha = (int) Math.max(8, Math.min(255, (LIFE - (now - l.time)) * 255 / 1000));
                int w = font.getWidth(l.text);
                ctx.fill(4, y - 3, 12 + w, y + 11, (alpha / 2) << 24);
                if (l.mine) ctx.fill(4, y - 3, 6, y + 11, alpha << 24 | 0xFF3030);
                ctx.drawTextWithShadow(font, l.text, 8, y, alpha << 24 | 0xFFFFFF);
                y += 16;
            }
            if (myKills > 0) ctx.drawTextWithShadow(font, "Твои фраги: " + myKills, 8, y, 0xFFFFD040);
        });
    }
}
