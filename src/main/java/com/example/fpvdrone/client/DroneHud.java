package com.example.fpvdrone.client;

import com.example.fpvdrone.DroneEntity;
import com.example.fpvdrone.DroneMod;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.math.Vec3d;

import java.util.Locale;
import java.util.Random;

// Интерфейс в стиле FPV: цифры, прицел, лопасти, нос дрона и помехи
public class DroneHud {
    private static final int WHITE = 0xFFFFFFFF, DARK = 0xE6101014;
    private static final Random RND = new Random();
    private static Vec3d last = Vec3d.ZERO;
    private static int ticks, lost;
    private static double speed; // км/ч

    static void reset(DroneEntity d) { last = d.getPos(); ticks = 0; lost = 0; speed = 0; }
    static void lostSignal() { lost = 700; } // миллисекунды берём ниже
    private static long lostUntil;

    static void tick(MinecraftClient client, DroneEntity d) {
        ticks++;
        speed = speed * 0.7 + d.getPos().distanceTo(last) * 72 * 0.3;
        last = d.getPos();
    }

    static void render(DrawContext ctx) {
        var mc = MinecraftClient.getInstance();
        int w = ctx.getScaledWindowWidth(), h = ctx.getScaledWindowHeight();
        if (lost > 0) { lostUntil = System.currentTimeMillis() + lost; lost = 0; }
        var drone = DroneClient.drone;
        if (drone == null || mc.player == null) {
            if (System.currentTimeMillis() < lostUntil) noise(ctx, w, h, 1f);
            return;
        }
        double dist = drone.distanceTo(mc.player);
        float bad = (float) Math.min(1, dist / drone.range());
        noise(ctx, w, h, drone.linked() ? 0 : bad * bad);
        if (drone.linked()) text(ctx, "LINK", 6, 40);

        // лопасти
        int jitter = RND.nextInt(3) - 1;
        blade(ctx, 0, h * 8 / 100, w * 12 / 100, h * 7 / 100 + jitter, 3);
        blade(ctx, 0, h * 34 / 100, w * 35 / 100, h * 33 / 100 - jitter, 6);
        blade(ctx, 0, h * 43 / 100, w * 30 / 100, h * 50 / 100 + jitter, 10);
        blade(ctx, w, h * 30 / 100, w * 65 / 100, h * 28 / 100 + jitter, 6);
        blade(ctx, w, h * 43 / 100, w * 62 / 100, h * 51 / 100 - jitter, 10);

        // нос дрона
        int rx = w * 18 / 100, ry = h * 13 / 100;
        for (int y = 0; y < ry; y++) {
            double k = 1 - (double) y / ry;
            int half = (int) (rx * Math.sqrt(1 - k * k));
            ctx.fill(w / 2 - half, h - ry + y, w / 2 + half, h - ry + y + 1, y < 5 ? 0xFFC8741E : 0xFFE4E4E4);
        }

        // прицел: ромб, точка и галочки по бокам
        int cx = w / 2, cy = h / 2;
        for (int i = -7; i <= 7; i++) {
            int e = 7 - Math.abs(i);
            ctx.fill(cx + i, cy - e, cx + i + 1, cy - e + 1, WHITE);
            ctx.fill(cx + i, cy + e, cx + i + 1, cy + e + 1, WHITE);
        }
        ctx.fill(cx - 1, cy - 1, cx + 2, cy + 2, WHITE);
        ctx.fill(cx, cy - 13, cx + 1, cy - 9, WHITE);
        ctx.fill(cx, cy + 10, cx + 1, cy + 14, WHITE);
        for (int side = -1; side <= 1; side += 2) {
            for (int t = 12; t <= 20; t += 4) ctx.fill(cx + side * t, cy - 3, cx + side * t + 1, cy + 4, WHITE);
            for (int n = 0; n < 3; n++) {
                int x = cx + side * (36 + n * 20);
                for (int i = 0; i <= 3; i++) {
                    ctx.fill(x - 3 + i, cy - 2 + i, x - 2 + i, cy - 1 + i, WHITE);
                    ctx.fill(x + 3 - i, cy - 2 + i, x + 4 - i, cy - 1 + i, WHITE);
                }
            }
        }

        // цифры (напряжение и ток декоративные)
        double volts = Math.max(3.30, 4.20 - ticks * 0.00012);
        double amps = 1.0 + speed * 0.25 + RND.nextInt(5) * 0.01;
        text(ctx, String.format(Locale.ROOT, "%.0f km/h", speed), 10, h * 45 / 100);
        text(ctx, String.format(Locale.ROOT, "%.2f A", amps), 6, h * 65 / 100);
        text(ctx, String.format(Locale.ROOT, "%.2f V", volts), 6, h * 74 / 100);
        text(ctx, String.format("FLY %02d:%02d", ticks / 1200, ticks / 20 % 60), w - 120, h * 65 / 100);
        text(ctx, String.format(Locale.ROOT, "ALT %.0f", drone.getY() - mc.player.getY()), w - 90, h * 82 / 100);
        text(ctx, String.format(Locale.ROOT, "SIG %.0f%%", 100 - bad * 99), w - 100, 8);
        text(ctx, String.format(Locale.ROOT, "%.0f m", dist), 6, 8);
        text(ctx, DroneTricks.acro ? "ACRO" : "STAB", 6, 24);
        text(ctx, DroneTricks.race(), w / 2 - 70, 8);
    }

    private static void text(DrawContext ctx, String s, int x, int y) {
        ctx.getMatrices().push();
        ctx.getMatrices().translate(x, y, 0);
        ctx.getMatrices().scale(1.5f, 1.5f, 1);
        ctx.drawTextWithShadow(MinecraftClient.getInstance().textRenderer, s, 0, 0, WHITE);
        ctx.getMatrices().pop();
    }

    // сужающаяся лопасть от края экрана (x0) к кончику (x1)
    private static void blade(DrawContext ctx, int x0, int y0, int x1, int y1, int thick) {
        int n = Math.abs(x1 - x0), dir = x1 > x0 ? 1 : -1;
        for (int i = 0; i < n; i += 4) {
            float k = (float) i / n;
            int y = (int) (y0 + (y1 - y0) * k);
            int t = Math.max(1, (int) (thick * (1 - k)));
            int x = x0 + dir * i;
            ctx.fill(Math.min(x, x + dir * 4), y - t / 2, Math.max(x, x + dir * 4), y - t / 2 + t, DARK);
        }
    }

    // чем дальше дрон, тем хуже картинка
    private static void noise(DrawContext ctx, int w, int h, float q) {
        for (int y = 0; y < h; y += 8) ctx.fill(0, y, w, y + 1, 0x14000000);
        ctx.fill(0, 0, w, h, (int) (20 + q * 90) << 24 | 0x909090);
        for (int i = 0; i < 30 + (int) (q * 250); i++) {
            int x = RND.nextInt(w), y = RND.nextInt(h), c = RND.nextInt(256);
            ctx.fill(x, y, x + 1 + RND.nextInt(3), y + 1, 0x90000000 | c << 16 | c << 8 | c);
        }
        for (int i = 0; i < (int) (q * 14); i++) {
            int y = RND.nextInt(h);
            ctx.fill(0, y, w, y + 1 + RND.nextInt(5), 0x70B0B0B0);
        }
    }
}
