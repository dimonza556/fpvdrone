package com.example.fpvdrone.client;

import com.example.fpvdrone.Battle;
import com.example.fpvdrone.Defs;
import com.example.fpvdrone.SoldierEntity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.Box;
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
    private static boolean strategy;
    private final Set<Integer> selected = new HashSet<>();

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
        button(strategy ? "[СТРАТЕГИЯ]" : "[СТРОЙКА]", 0, () -> {
            strategy = !strategy;
            clearAndInit();
        });
        if (strategy) {
            button("Выбрать всех", 2, () -> mine().forEach(e -> selected.add(e.getId())));
            button("Стоять", 3, () -> order(Battle.HOLD, cx, cz));
            button("За мной", 4, () -> order(Battle.FOLLOW, cx, cz));
            button("Бой с ботом", 6, () -> battle(true));
            button("Бой с человеком", 7, () -> battle(false));
            button("Сменить сторону", 8, () -> ClientPlayNetworking.send(Battle.SIDE, PacketByteBufs.create()));
            button("Стоп бой", 9, () -> ClientPlayNetworking.send(Battle.STOP, PacketByteBufs.create()));
            return;
        }
        for (int i = 0; i < NAMES.length; i++) {
            int t = i;
            button(NAMES[i], i + 1, () -> {
                tool = t;
                variant = 0;
            });
        }
        button("АВТО-КАРТА", 17, this::generate);
        button("Тип >>>", 10, () -> variant = (variant + 1) % variants());
        button("Тип <<<", 11, () -> variant = (variant + variants() - 1) % variants());
        button("Зигзаг вкл/выкл", 12, () -> zigzag = !zigzag);
        button("Зеркало вкл/выкл", 13, () -> mirror = !mirror);
        button("Убрать из плана", 14, () -> { if (!PLAN.isEmpty()) PLAN.remove(PLAN.size() - 1); });
        button("ПОСТРОИТЬ", 15, this::build);
        button("Снести стройку", 16, () -> ClientPlayNetworking.send(War.UNDO, PacketByteBufs.create()));
    }

    private List<SoldierEntity> mine() {
        return client.world.getEntitiesByClass(SoldierEntity.class,
                new Box(cx - 48, -64, cz - 48, cx + 48, 320, cz + 48),
                e -> e.side() == BattleClient.team && e.isAlive());
    }

    private void order(int command, int x, int z) {
        var out = PacketByteBufs.create();
        out.writeInt(command);
        out.writeInt(x);
        out.writeInt(z);
        out.writeIntArray(selected.isEmpty()
                ? mine().stream().mapToInt(e -> e.getId()).limit(100).toArray()
                : selected.stream().mapToInt(Integer::intValue).limit(100).toArray());
        ClientPlayNetworking.send(Battle.ORDER, out);
    }

    private void battle(boolean bot) {
        if (BattleClient.active) return;
        int x = cx, z = cz;
        generate();
        build(); // строим карту, затем запускаем бой
        var out = PacketByteBufs.create();
        out.writeBoolean(bot);
        out.writeInt(x);
        out.writeInt(z);
        ClientPlayNetworking.send(Battle.START, out);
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
                .dimensions(4, 4 + row * 13, 92, 12).build());
    }

    private int[] toWorld(double mx, double my) {
        int i = (int) Math.floor((mx - left) / cell), j = (int) Math.floor((my - top) / cell);
        if (i < 0 || j < 0 || i >= SIZE || j >= SIZE) return null;
        return new int[]{cx - SIZE / 2 + i, cz - SIZE / 2 + j};
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        from = toWorld(mx, my);
        if (!strategy && from != null && tool == War.AUTO) PLAN.add(new ArrayList<>()); // новая линия
        return from != null || super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        int[] to = toWorld(mx, my);
        if (strategy && from != null && to != null) {
            int x1 = Math.min(from[0], to[0]), x2 = Math.max(from[0], to[0]);
            int z1 = Math.min(from[1], to[1]), z2 = Math.max(from[1], to[1]);
            var inside = mine().stream().filter(e -> e.getBlockX() >= x1 - 1 && e.getBlockX() <= x2 + 1
                    && e.getBlockZ() >= z1 - 1 && e.getBlockZ() <= z2 + 1).toList();
            if (x2 - x1 > 2 || z2 - z1 > 2 || !inside.isEmpty()) { // выбор рамкой или кликом по бойцу
                selected.clear();
                inside.forEach(e -> selected.add(e.getId()));
            } else {
                order(Battle.MOVE, to[0], to[1]);
            }
            from = null;
            return true;
        }
        if (from != null && to != null && tool != War.AUTO) add(from, to);
        from = null;
        return super.mouseReleased(mx, my, button);
    }

    // карандаш: пока тянешь мышь, линия идёт за ней
    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        int[] to = toWorld(mx, my);
        if (!strategy && tool == War.AUTO && from != null && to != null && !PLAN.isEmpty()
                && Math.hypot(to[0] - from[0], to[1] - from[1]) >= 3) {
            List<int[]> stroke = PLAN.get(PLAN.size() - 1);
            stroke.add(new int[]{War.AUTO, from[0], from[1], to[0], to[1]});
            from = to;
        }
        return true;
    }

    private final List<int[]> used = new ArrayList<>(); // занятые места

    private int height(int x, int z) {
        var w = client.world;
        int y = w.getTopY(Heightmap.Type.MOTION_BLOCKING, x, z) - 1;
        while (y > w.getBottomY() && (w.getBlockState(new BlockPos(x, y, z)).isIn(BlockTags.LOGS)
                || w.getBlockState(new BlockPos(x, y, z)).isIn(BlockTags.LEAVES))) y--;
        return y;
    }

    private boolean water(int x, int z) {
        return !client.world.getFluidState(new BlockPos(x, height(x, z), z)).isEmpty();
    }

    // поле боя под местность: линии идут по гребням и обходят воду, объекты ищут ровное место
    private void generate() {
        PLAN.clear();
        used.clear();
        var r = new Random();
        for (int side = -1; side <= 1; side += 2) {
            int team = side < 0 ? 0 : 1, obj = War.OBJ_RED + team;
            List<int[]> front = path(cx - 40, cz + side * 16, 11, r);
            List<int[]> back = path(cx - 24, cz + side * 29, 7, r);
            for (int i : new int[]{1 + r.nextInt(2), 4 + r.nextInt(2)}) { // ходы сообщения
                int[] a = back.get(i), b = front.get(i + 2);
                one(War.AUTO, a[0], a[1], b[0], b[1]);
            }
            for (int x = -42; x < 40; x += 28) { // проволока повторяет изгиб передовой, с проходами
                int[] a = front.get((x + 42) / 8), b = front.get(Math.min(10, (x + 42) / 8 + 2));
                one(War.WIRE, a[0], a[1] - side * 7, b[0], b[1] - side * 7);
            }
            // пулемёты на самых высоких точках передовой
            int nestShift = side * 3;
            front.stream().sorted(Comparator.comparingInt(p -> -height(p[0], p[1]))).limit(2 + r.nextInt(2))
                .forEach(p -> point(War.NEST, p[0], p[1] - nestShift));
            for (int i = 0; i < front.size(); i++)
                point(War.RED + team + 16 * (i < 5 ? i : r.nextInt(5)), front.get(i)[0], front.get(i)[1]);
            for (int i = -1; i <= 1; i += 2)
                spot(War.BUNKER + 16 * r.nextInt(3), cx + i * 34, cz + side * 29, 5);
            for (int i = 0; i < 3 + r.nextInt(3); i++)
                spot(obj + 16 * new int[]{0, 1, 3, 4, 5}[r.nextInt(5)], cx - 32 + i * 16, cz + side * 37, 6);
            int[] rear = {19, 11, 15, 16, 12, 17, 18};
            for (int i = 0; i < rear.length; i++)
                spot(obj + 16 * rear[i], cx - 36 + i * 12, cz + side * 44, 3);
            spot(obj + 16 * Defs.RECON, cx + 38, cz + side * 38, 3);
        }
    }

    // ломаная линия: каждый следующий узел выбирается по рельефу
    private List<int[]> path(int startX, int baseZ, int count, Random r) {
        List<int[]> nodes = new ArrayList<>(), segments = new ArrayList<>();
        int z = baseZ;
        for (int i = 0; i < count; i++) {
            int x = startX + i * 8, best = z;
            double bestCost = Double.MAX_VALUE;
            int prev = i == 0 ? height(x, baseZ) : height(x - 8, z);
            for (int c = baseZ - 5; c <= baseZ + 5; c++) {
                int h = height(x, c);
                double cost = Math.abs(h - prev) * 3 + Math.abs(c - z) * 0.6 - (h - prev)
                        + (water(x, c) ? 100 : 0) + r.nextDouble() * 2;
                if (cost < bestCost) {
                    bestCost = cost;
                    best = c;
                }
            }
            z = best;
            nodes.add(new int[]{x, z});
            if (i > 0) segments.add(new int[]{War.AUTO, x - 8, nodes.get(i - 1)[1], x, z});
        }
        PLAN.add(segments);
        return nodes;
    }

    // ставит объект на самое ровное сухое место рядом с желаемым
    private void spot(int code, int x, int z, int search) {
        int bx = x, bz = z;
        double bestCost = Double.MAX_VALUE;
        for (int px = x - search; px <= x + search; px += 2) for (int pz = z - 3; pz <= z + 3; pz += 2) {
            int h = height(px, pz);
            double cost = Math.hypot(px - x, pz - z) * 0.3 + (water(px, pz) ? 100 : 0);
            for (int[] d : new int[][]{{3, 0}, {-3, 0}, {0, 3}, {0, -3}})
                cost += Math.abs(height(px + d[0], pz + d[1]) - h) * 4;
            for (int[] u : used) if (Math.hypot(px - u[0], pz - u[1]) < 7) cost += 80;
            if (cost < bestCost) {
                bestCost = cost;
                bx = px;
                bz = pz;
            }
        }
        if (water(bx, bz)) return; // кругом вода: пропускаем
        used.add(new int[]{bx, bz});
        point(code, bx, bz);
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
        if (strategy) {
            for (var e : client.world.getEntitiesByClass(SoldierEntity.class,
                    new Box(cx - 48, -64, cz - 48, cx + 48, 320, cz + 48), LivingEntity::isAlive)) {
                if (selected.contains(e.getId())) dot(ctx, e.getBlockX() - 1, e.getBlockZ() - 1, 0xFFFFFF00, 3);
                dot(ctx, e.getBlockX(), e.getBlockZ(), e.side() == 0 ? 0xFFFF2020 : 0xFF2070FF, 1);
            }
            if (from != null && toWorld(mx, my) != null)
                ctx.drawBorder(left + (from[0] - cx + SIZE / 2) * cell, top + (from[1] - cz + SIZE / 2) * cell,
                        Math.max(1, (toWorld(mx, my)[0] - from[0]) * cell),
                        Math.max(1, (toWorld(mx, my)[1] - from[1]) * cell), 0xFFFFFF00);
            ctx.drawTextWithShadow(textRenderer, "Ты за " + (BattleClient.team == 0 ? "КРАСНЫХ" : "СИНИХ")
                    + ". Выбрано бойцов: " + selected.size(), 100, 2, 0xFFFFFF);
            super.render(ctx, mx, my, delta);
            return;
        }
        ctx.drawTextWithShadow(textRenderer, "Выбрано: " + NAMES[tool] + " " + variantName()
                + (zigzag ? "  [зигзаг]" : "") + (mirror ? "  [зеркало]" : ""), 100, 2, 0xFFFFFF);
        super.render(ctx, mx, my, delta);
    }

    @Override
    public boolean shouldPause() { return false; }
}
