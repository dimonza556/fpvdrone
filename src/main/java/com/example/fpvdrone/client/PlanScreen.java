package com.example.fpvdrone.client;

import com.example.fpvdrone.Defs;
import com.example.fpvdrone.DroneMod;
import com.example.fpvdrone.War;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;

import java.util.*;

// Карта сверху: север вверху, игрок в центре
public class PlanScreen extends Screen {
    private static final int SIZE = 96;
    private static final String[] NAMES = {"Окоп", "Проволока", "Блиндаж", "Гнездо", "Красные", "Синие", "Объект кр.", "Объект син.", "Авто-окоп"};
    private static int variant;
    private static final int[] COLORS = {0xFF6B4423, 0xFFBBBBBB, 0xFF3A2A18, 0xFFE0C070, 0xFFE03030, 0xFF3060E0, 0xFFFF8000, 0xFF00D0D0, 0xFF8B5A2B};
    // каждое действие = список отрезков {инструмент, x1, z1, x2, z2}
    private static final List<List<int[]>> PLAN = new ArrayList<>();
    private static int tool;
    private static boolean zigzag = true, mirror;

    // карта лежит в одной текстуре: один вызов отрисовки вместо тысяч
    private static final Identifier MAP_ID = DroneMod.id("plan_map");
    private static NativeImageBackedTexture texture;
    private int cx, cz, left, top, cell;
    private int[] from;

    public PlanScreen() { super(Text.literal("Планшет командира")); }

    @Override
    protected void init() {
        var world = client.world;
        cx = client.player.getBlockX();
        cz = client.player.getBlockZ();
        if (texture == null) {
            texture = new NativeImageBackedTexture(new NativeImage(SIZE, SIZE, false));
            client.getTextureManager().registerTexture(MAP_ID, texture);
        }
        for (int i = 0; i < SIZE; i++) for (int j = 0; j < SIZE; j++) {
            int x = cx - SIZE / 2 + i, z = cz - SIZE / 2 + j;
            BlockPos p = new BlockPos(x, world.getTopY(Heightmap.Type.WORLD_SURFACE, x, z) - 1, z);
            int c = world.getBlockState(p).getMapColor(world, p).color;
            // NativeImage хранит цвет как ABGR
            texture.getImage().setColor(i, j,
                    0xFF000000 | (c & 0xFF) << 16 | (c & 0xFF00) | (c >> 16 & 0xFF));
        }
        texture.upload();
        cell = Math.max(1, Math.min((height - 10) / SIZE, (width - 110) / SIZE));
        left = 100 + (width - 100 - SIZE * cell) / 2;
        top = (height - SIZE * cell) / 2;
        for (int i = 0; i < NAMES.length; i++) {
            int t = i;
            button(NAMES[i], i, () -> {
                tool = t;
                variant = 0;
            });
        }
        button("АВТО-КАРТА", 16, this::generate);
        button("Тип >>>", 9, () -> variant = (variant + 1) % variants());
        button("Тип <<<", 10, () -> variant = (variant + variants() - 1) % variants());
        button("Зигзаг вкл/выкл", 11, () -> zigzag = !zigzag);
        button("Зеркало вкл/выкл", 12, () -> mirror = !mirror);
        button("Убрать из плана", 13, () -> { if (!PLAN.isEmpty()) PLAN.remove(PLAN.size() - 1); });
        button("ПОСТРОИТЬ", 14, this::build);
        button("Снести стройку", 15, () -> ClientPlayNetworking.send(War.UNDO, PacketByteBufs.create()));
    }

    private static int variants() {
        return tool == War.TRENCH ? Defs.TRENCHES.length : tool == War.BUNKER ? Defs.BUNKERS.length
                : tool == War.AUTO ? 1 : tool >= War.OBJ_RED ? Defs.OBJECTS.length
                : tool >= War.RED ? Defs.ROLES.length : 1;
    }

    private static String variantName() {
        return tool == War.TRENCH ? Defs.TRENCHES[variant].name() : tool == War.BUNKER ? Defs.BUNKERS[variant]
                : tool == War.AUTO ? "" : tool >= War.OBJ_RED ? Defs.OBJECTS[variant].name()
                : tool >= War.RED ? Defs.ROLES[variant] : "";
    }

    private void button(String name, int row, Runnable action) {
        // две колонки, чтобы всё помещалось
        addDrawableChild(ButtonWidget.builder(Text.literal(name), b -> action.run())
                .dimensions(4, 12 + row * 13, 92, 12).build());
    }

    private int[] toWorld(double mx, double my) {
        int i = (int) Math.floor((mx - left) / cell), j = (int) Math.floor((my - top) / cell);
        if (i < 0 || j < 0 || i >= SIZE || j >= SIZE) return null;
        return new int[]{cx - SIZE / 2 + i, cz - SIZE / 2 + j};
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        from = toWorld(mx, my);
        if (from != null && tool == War.AUTO) PLAN.add(new ArrayList<>()); // новая линия
        return from != null || super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        int[] to = toWorld(mx, my);
        if (from != null && to != null && tool != War.AUTO) add(from, to);
        from = null;
        return super.mouseReleased(mx, my, button);
    }

    // карандаш: пока тянешь мышь, линия идёт за ней
    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        int[] to = toWorld(mx, my);
        if (tool == War.AUTO && from != null && to != null && !PLAN.isEmpty()
                && Math.hypot(to[0] - from[0], to[1] - from[1]) >= 3) {
            List<int[]> stroke = PLAN.get(PLAN.size() - 1);
            stroke.add(new int[]{War.AUTO, from[0], from[1], to[0], to[1]});
            from = to;
        }
        return true;
    }

    // целое поле боя: два лагеря, красные на севере, синие на юге
    private void generate() {
        PLAN.clear();
        var r = new Random();
        for (int side = -1; side <= 1; side += 2) {
            int team = side < 0 ? 0 : 1, front = cz + side * 14;
            List<int[]> trench = new ArrayList<>();
            int px = cx - 40, pz = front;
            for (int x = cx - 32; x <= cx + 40; x += 8) {
                int z = front + r.nextInt(7) - 3;
                trench.add(new int[]{War.AUTO, px, pz, x, z});
                px = x;
                pz = z;
            }
            PLAN.add(trench);
            one(War.WIRE, cx - 42, front - side * 6, cx + 42, front - side * 6);
            for (int[] s : trench) if (r.nextInt(5) > 0)
                point(War.RED + team + 16 * r.nextInt(Defs.ROLES.length), s[3], s[4]);
            for (int i = -1; i <= 1; i += 2) point(War.BUNKER + 16 * r.nextInt(3), cx + i * 20, front + side * 9);
            point(War.NEST, cx + r.nextInt(17) - 8, front - side * 3);
            for (int i = 0; i < 4; i++)
                point(War.OBJ_RED + team + 16 * r.nextInt(10), cx - 30 + i * 20, front + side * 20);
            for (int i = 0; i < 5; i++)
                point(War.OBJ_RED + team + 16 * (10 + r.nextInt(10)), cx - 32 + i * 16, front + side * 29);
        }
    }

    private void point(int code, int x, int z) { one(code, x, z, x, z); }

    private void one(int code, int x1, int z1, int x2, int z2) {
        PLAN.add(new ArrayList<>(List.of(new int[]{code, x1, z1, x2, z2})));
    }

    private void add(int[] a, int[] b) {
        List<int[]> action = new ArrayList<>();
        if (tool >= War.BUNKER) {
            action.add(new int[]{tool + 16 * variant, b[0], b[1], b[0], b[1]});
        } else {
            double dx = b[0] - a[0], dz = b[1] - a[1], len = Math.max(1, Math.hypot(dx, dz));
            int parts = tool == War.TRENCH && zigzag ? Math.max(1, (int) (len / 6)) : 1;
            int px = a[0], pz = a[1];
            for (int k = 1; k <= parts; k++) {
                int off = k == parts ? 0 : (k % 2 == 0 ? -2 : 2);
                int x = (int) Math.round(a[0] + dx * k / parts - dz / len * off);
                int z = (int) Math.round(a[1] + dz * k / parts + dx / len * off);
                action.add(new int[]{tool + 16 * variant, px, pz, x, z});
                px = x;
                pz = z;
            }
        }
        if (mirror) { // копия для противника по другую сторону от центра
            for (int[] s : new ArrayList<>(action)) {
                int k = s[0] % 16;
                // цвет меняется на противоположный: 4<->5, 6<->7
                int t = (k >= War.RED && k < War.AUTO ? k ^ 1 : k) + s[0] / 16 * 16;
                action.add(new int[]{t, s[1], 2 * cz - s[2], s[3], 2 * cz - s[4]});
            }
        }
        PLAN.add(action);
    }

    private void build() {
        var out = PacketByteBufs.create();
        List<int[]> all = PLAN.stream().flatMap(List::stream).limit(600).toList();
        out.writeInt(all.size());
        all.forEach(out::writeIntArray);
        ClientPlayNetworking.send(War.BUILD, out);
        PLAN.clear();
        close();
    }

    private void dot(DrawContext ctx, int x, int z, int color, int size) {
        int px = left + (x - cx + SIZE / 2) * cell, py = top + (z - cz + SIZE / 2) * cell;
        ctx.fill(px, py, px + size * cell, py + size * cell, color);
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        renderBackground(ctx);
        ctx.drawTexture(MAP_ID, left, top, SIZE * cell, SIZE * cell, 0, 0, SIZE, SIZE, SIZE, SIZE);
        for (var action : PLAN) for (int[] s : action) {
            int n = Math.max(1, Math.max(Math.abs(s[3] - s[1]), Math.abs(s[4] - s[2])));
            for (int k = 0; k <= n; k++)
                dot(ctx, s[1] + (s[3] - s[1]) * k / n, s[2] + (s[4] - s[2]) * k / n,
                        COLORS[s[0] % 16] & 0xCCFFFFFF, s[0] % 16 == War.WIRE ? 1 : s[0] % 16 == War.BUNKER ? 4 : s[0] % 16 == War.AUTO ? 3 : 2);
        }
        dot(ctx, cx, cz, 0xFFFFFFFF, 2);
        ctx.drawTextWithShadow(textRenderer, "Выбрано: " + NAMES[tool] + " " + variantName()
                + (zigzag ? "  [зигзаг]" : "") + (mirror ? "  [зеркало]" : ""), 100, 2, 0xFFFFFF);
        super.render(ctx, mx, my, delta);
    }

    @Override
    public boolean shouldPause() { return false; }
}
