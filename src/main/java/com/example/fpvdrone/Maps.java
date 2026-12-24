package com.example.fpvdrone;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;

import java.util.*;

// Готовые карты. Координаты относительно центра: красные на -z, синие на +z
public class Maps {
    public static final String[] NAMES = {"Фронт", "Бункеры", "Пустыня"};
    private static final int HX = 40, HZ = 48;

    // depth: на сколько пол ниже земли, roof == null: открытый участок
    private record Theme(int depth, Block wall, Block floor, Block roof, Block accent, Block light) {}

    private static final Theme EARTH = new Theme(3, Blocks.SPRUCE_PLANKS, Blocks.COARSE_DIRT, null,
            Blocks.STRIPPED_SPRUCE_LOG, null);
    private static final Theme SANDBAG = new Theme(3, Blocks.SANDSTONE, Blocks.PACKED_MUD, null,
            Blocks.CUT_SANDSTONE, null);
    private static final Theme DUGOUT = new Theme(4, Blocks.STRIPPED_SPRUCE_LOG, Blocks.SPRUCE_PLANKS,
            Blocks.SPRUCE_LOG, Blocks.DARK_OAK_LOG, Blocks.OCHRE_FROGLIGHT);
    private static final Theme MINE = new Theme(6, Blocks.COBBLED_DEEPSLATE, Blocks.PACKED_MUD,
            Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_LOG, Blocks.OCHRE_FROGLIGHT);
    private static final Theme STONE = new Theme(6, Blocks.STONE_BRICKS, Blocks.COBBLESTONE,
            Blocks.STONE_BRICKS, Blocks.CHISELED_STONE_BRICKS, Blocks.SEA_LANTERN);
    private static final Theme CONCRETE = new Theme(6, Blocks.LIGHT_GRAY_CONCRETE, Blocks.GRAY_CONCRETE,
            Blocks.SMOOTH_STONE, Blocks.YELLOW_CONCRETE, Blocks.SEA_LANTERN);
    private static final Theme ARMORY = new Theme(6, Blocks.GRAY_CONCRETE, Blocks.POLISHED_ANDESITE,
            Blocks.SMOOTH_STONE, Blocks.IRON_BLOCK, Blocks.SEA_LANTERN);
    private static final Theme SEWER = new Theme(5, Blocks.CUT_SANDSTONE, Blocks.SMOOTH_STONE,
            Blocks.SMOOTH_SANDSTONE, Blocks.TERRACOTTA, Blocks.OCHRE_FROGLIGHT);

    private static class Cell {
        int floor;
        Theme theme;
        boolean light;
    }

    private record Arch(int x, int z, boolean alongX, int half, Theme theme) {}

    private final ServerWorld world;
    private final int cx, cz;
    private int base;
    private final Random r = new Random();
    private final LinkedHashMap<BlockPos, BlockState> old = new LinkedHashMap<>();
    private final Map<List<Integer>, Cell> cells = new LinkedHashMap<>();
    private final List<Arch> arches = new ArrayList<>();
    private final List<Entity> units = new ArrayList<>();

    private Maps(ServerWorld world, int cx, int cz) {
        this.world = world;
        this.cx = cx;
        this.cz = cz;
    }

    static void build(ServerPlayerEntity player, int map, int x, int z) {
        Maps m = new Maps(player.getServerWorld(), x, z);
        boolean desert = map == 2;
        m.prepare(desert ? Blocks.SMOOTH_SANDSTONE : Blocks.COARSE_DIRT, desert ? Blocks.SANDSTONE : Blocks.DIRT);
        if (map == 0) m.front();
        else if (map == 1) m.bunkers();
        else m.town();
        War.remember(m.world, m.old, m.units);
        // чтобы игрок не оказался внутри новой карты
        player.teleport(m.world, x + 0.5, m.base + 8, z + 0.5, player.getYaw(), 40);
        player.getAbilities().flying = true;
        player.sendAbilitiesUpdate();
    }

    private void set(int x, int y, int z, Block block) {
        BlockPos p = new BlockPos(cx + x, y, cz + z);
        BlockState s = world.getBlockState(p);
        if (s.isOf(block) || s.hasBlockEntity() || s.isOf(Blocks.BEDROCK)) return;
        old.putIfAbsent(p, s);
        world.setBlockState(p, block.getDefaultState(), Block.NOTIFY_LISTENERS);
    }

    // ровная площадка: всё выше земли убрать, ямы засыпать
    private void prepare(Block top, Block soil) {
        List<Integer> heights = new ArrayList<>();
        for (int x = -HX; x <= HX; x += 8) for (int z = -HZ; z <= HZ; z += 8) {
            world.getChunk((cx + x) >> 4, (cz + z) >> 4);
            heights.add(world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, cx + x, cz + z) - 1);
        }
        Collections.sort(heights);
        base = Math.max(heights.get(heights.size() / 2), world.getBottomY() + 10);
        for (int x = -HX; x <= HX; x++) for (int z = -HZ; z <= HZ; z++) {
            for (int y = base + 16; y > base; y--) set(x, y, z, Blocks.AIR);
            for (int y = base - 8; y < base; y++) {
                BlockState s = world.getBlockState(new BlockPos(cx + x, y, cz + z));
                if (s.isReplaceable() || !s.getFluidState().isEmpty()) set(x, y, z, soil);
            }
            set(x, base, z, !top.equals(Blocks.COARSE_DIRT) || r.nextInt(4) > 0 ? top : Blocks.ROOTED_DIRT);
        }
    }

    private void cell(int x, int z, int floor, Theme theme) {
        Cell c = cells.computeIfAbsent(List.of(x, z), k -> {
            Cell n = new Cell();
            n.floor = floor;
            n.theme = theme;
            return n;
        });
        c.floor = Math.min(c.floor, floor);
        if (theme.roof() != null) c.theme = theme;
    }

    /*
     * Ход по точкам {x,z}. Темы делят его на равные участки, на стыках ставятся порталы.
     * start/end: глубина на концах (0 = выход на поверхность).
     */
    private void path(int half, int start, int end, int[][] points, Theme... themes) {
        List<int[]> line = new ArrayList<>();
        for (int i = 1; i < points.length; i++) {
            int[] a = points[i - 1], b = points[i];
            int n = Math.max(1, Math.max(Math.abs(b[0] - a[0]), Math.abs(b[1] - a[1])));
            for (int k = i == 1 ? 0 : 1; k <= n; k++) line.add(new int[]{
                    a[0] + Math.round((b[0] - a[0]) * k / (float) n), a[1] + Math.round((b[1] - a[1]) * k / (float) n)});
        }
        int n = line.size();
        Theme previous = null;
        for (int i = 0; i < n; i++) {
            Theme t = themes[i * themes.length / n];
            int depth = Math.min(t.depth(), Math.min(start + i, end + n - 1 - i));
            int[] p = line.get(i);
            for (int dx = -half; dx <= half; dx++) for (int dz = -half; dz <= half; dz++)
                cell(p[0] + dx, p[1] + dz, base - depth, t);
            if (t.roof() != null && i % 5 == 2) cells.get(List.of(p[0], p[1])).light = true;
            int[] q = line.get(Math.min(n - 1, i + 1)), o = line.get(Math.max(0, i - 1));
            boolean alongX = Math.abs(q[0] - o[0]) >= Math.abs(q[1] - o[1]);
            if (previous != null && previous != t || t.roof() != null && i % 6 == 0)
                arches.add(new Arch(p[0], p[1], alongX, half, t));
            previous = t;
        }
    }

    private void room(int x, int z, int rx, int rz, Theme t) {
        for (int dx = -rx; dx <= rx; dx++) for (int dz = -rz; dz <= rz; dz++) {
            cell(x + dx, z + dz, base - t.depth(), t);
            if (Math.floorMod(dx, 4) == 0 && Math.floorMod(dz, 4) == 0) cells.get(List.of(x + dx, z + dz)).light = true;
        }
        // колонны в больших залах
        if (rx >= 5) for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2)
            columns.add(new int[]{x + sx * (rx - 2), z + sz * (rz - 2)});
    }

    private final List<int[]> columns = new ArrayList<>();

    private void carve() {
        // соседние полы отличаются не больше чем на блок
        Deque<List<Integer>> queue = new ArrayDeque<>(cells.keySet());
        int[][] sides = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!queue.isEmpty()) {
            List<Integer> c = queue.poll();
            for (int[] d : sides) {
                List<Integer> key = List.of(c.get(0) + d[0], c.get(1) + d[1]);
                Cell n = cells.get(key);
                if (n != null && n.floor > cells.get(c).floor + 1) {
                    n.floor = cells.get(c).floor + 1;
                    queue.add(key);
                }
            }
        }
        cells.forEach((k, c) -> {
            int x = k.get(0), z = k.get(1);
            boolean roofed = c.theme.roof() != null && c.floor + 5 <= base + 1;
            set(x, c.floor, z, c.theme.floor());
            for (int y = c.floor + 1; y <= (roofed ? c.floor + 4 : base + 6); y++) set(x, y, z, Blocks.AIR);
            if (roofed) set(x, c.floor + 5, z, c.light ? c.theme.light() : c.theme.roof());
            for (int[] d : sides) {
                int nx = x + d[0], nz = z + d[1];
                if (cells.containsKey(List.of(nx, nz))) continue;
                for (int y = c.floor; y <= Math.min(base, c.floor + 5); y++) set(nx, y, nz, c.theme.wall());
            }
        });
        // порталы на стыках и крепи в туннелях: стойки в стенах и балка под потолком
        for (Arch a : arches) {
            Cell c = cells.get(List.of(a.x, a.z));
            if (c.floor + 5 > base + 1) continue;
            for (int o = -a.half - 1; o <= a.half + 1; o++) {
                int x = a.alongX ? a.x : a.x + o, z = a.alongX ? a.z + o : a.z;
                boolean wall = !cells.containsKey(List.of(x, z));
                if (wall) for (int y = c.floor + 1; y <= c.floor + 4; y++) set(x, y, z, a.theme.accent());
                else if (Math.abs(o) <= a.half) set(x, c.floor + 4, z, a.theme.accent());
            }
        }
        for (int[] p : columns) {
            Cell c = cells.get(List.of(p[0], p[1]));
            for (int y = c.floor + 1; y <= c.floor + 4; y++) set(p[0], y, p[1], c.theme.accent());
        }
    }

    private void box(int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++)
            set(x, y, z, block);
    }

    private void crate(int x, int z, int y, int height) {
        box(x, y, z, x + 1, y, z + 1, Blocks.SPRUCE_PLANKS);
        if (height > 1) set(x, y + 1, z, Blocks.STRIPPED_SPRUCE_LOG);
    }

    private void soldiers() {
        int[] roles = {0, 0, 1, 2, 3, 4, 0, 1};
        for (int side = 0; side < 2; side++) for (int i = 0; i < roles.length; i++) {
            SoldierEntity s = new SoldierEntity(War.SOLDIER, world);
            s.setSide(side);
            s.setRole(roles[i]);
            spawn(s, i * 3 - 11, base + 1, side == 0 ? -43 : 43);
        }
    }

    private void object(int kind, int team, int x, int y, int z) {
        TargetEntity t = new TargetEntity(War.TARGET, world);
        t.setup(kind, team);
        spawn(t, x, y, z);
    }

    private void spawn(Entity e, int x, int y, int z) {
        e.refreshPositionAndAngles(cx + x + 0.5, y, cz + z + 0.5, z < 0 ? 0 : 180, 0);
        world.spawnEntity(e);
        units.add(e);
    }

    // Фронт: две линии окопов, под нейтральной полосой сеть туннелей с бетонным штабом
    private void front() {
        int[][][] lines = new int[2][][];
        for (int side = -1; side <= 1; side += 2) {
            int[][] line = new int[10][];
            for (int i = 0; i < 10; i++)
                line[i] = new int[]{-36 + i * 8, side * (24 + (i % 2 == 0 ? -2 : 2) + r.nextInt(3) - 1)};
            lines[side < 0 ? 0 : 1] = line;
            path(1, 0, 0, line, EARTH, SANDBAG, DUGOUT, EARTH, DUGOUT, SANDBAG, EARTH);
            for (int i : new int[]{2, 7}) // ходы сообщения в тыл
                path(1, 0, 3, new int[][]{{line[i][0] + r.nextInt(7) - 3, side * 40},
                        {line[i][0] + r.nextInt(7) - 3, side * 32}, line[i]}, EARTH, SANDBAG);
        }
        // центральный туннель: дерево, камень, бетон и обратно
        room(0, 0, 7, 6, CONCRETE);
        for (int side = -1; side <= 1; side += 2) {
            int[][] line = lines[side < 0 ? 0 : 1];
            path(1, 3, 6, new int[][]{line[5], {side * -6, side * 16}, {0, side * 6}}, DUGOUT, MINE, STONE, CONCRETE);
            // боковые туннели
            int flank = side * 30, i = side < 0 ? 1 : 8;
            path(1, 3, 3, new int[][]{lines[0][i], {flank + r.nextInt(5) - 2, -10},
                    {flank - side * 5, 0}, {flank, 10}, lines[1][i]}, DUGOUT, MINE, STONE, MINE, DUGOUT);
            path(1, 6, 6, new int[][]{{side * 7, 0}, {side * 16, side * 4}, {flank - side * 5, 0}}, CONCRETE, STONE, MINE);
        }
        carve();
        // воронки, проволока с проходами и укрытия на нейтральной полосе
        for (int n = 0; n < 14; n++) {
            int x = r.nextInt(64) - 32, z = r.nextInt(28) - 14, size = 2 + r.nextInt(2);
            for (int dx = -size; dx <= size; dx++) for (int dz = -size; dz <= size; dz++) {
                double d = Math.hypot(dx, dz);
                if (d > size || cells.containsKey(List.of(x + dx, z + dz))) continue;
                set(x + dx, base, z + dz, Blocks.AIR);
                set(x + dx, base - 1, z + dz, d < size - 1 ? Blocks.BASALT : Blocks.COARSE_DIRT);
            }
        }
        for (int x = -38; x <= 38; x++) for (int z : new int[]{-17, 17})
            if (Math.floorMod(x, 13) > 2 && !cells.containsKey(List.of(x, z))) set(x, base + 1, z, War.WIRE_BLOCK);
        for (int x : new int[]{-22, -8, 9, 23}) for (int z : new int[]{-8, 8})
            if (!cells.containsKey(List.of(x, z))) box(x - 1, base + 1, z, x + 1, base + 1, z, Blocks.SANDSTONE_WALL);
        int floor = base - CONCRETE.depth() + 1;
        crate(-5, -5, floor, 2);
        crate(4, 3, floor, 2);
        soldiers();
        object(10, 0, 6, floor, -4); // ящик боеприпасов в штабе
        object(3, 0, -30, base + 1, -43);
        object(3, 1, 30, base + 1, 43);
    }

    // Бункеры: подземный комплекс из залов, у каждого перехода свой материал
    private void bunkers() {
        room(0, 0, 9, 8, CONCRETE);
        for (int side = -1; side <= 1; side += 2) {
            room(-26, side * 20, 6, 5, ARMORY);
            room(26, side * 20, 6, 5, STONE);
            room(0, side * 28, 5, 4, MINE);
            path(1, 6, 6, new int[][]{{0, side * 24}, {0, side * 8}}, MINE, STONE, CONCRETE);
            path(1, 6, 6, new int[][]{{-20, side * 20}, {-12, side * 12}, {-8, side * 6}}, ARMORY, STONE, CONCRETE);
            path(1, 6, 6, new int[][]{{20, side * 20}, {12, side * 12}, {8, side * 6}}, STONE, MINE, CONCRETE);
            path(1, 6, 6, new int[][]{{-20, side * 24}, {-5, side * 28}}, ARMORY, MINE);
            path(1, 6, 6, new int[][]{{5, side * 28}, {20, side * 24}}, MINE, STONE);
            for (int x : new int[]{-26, 26}) // входы с поверхности
                path(1, 0, 6, new int[][]{{x, side * 40}, {x, side * 25}}, SANDBAG, DUGOUT, x < 0 ? ARMORY : STONE);
        }
        path(1, 6, 6, new int[][]{{-26, -15}, {-30, 0}, {-26, 15}}, ARMORY, CONCRETE, MINE, CONCRETE, ARMORY);
        path(1, 6, 6, new int[][]{{26, -15}, {30, 0}, {26, 15}}, STONE, MINE, SEWER, MINE, STONE);
        carve();
        // руины наверху
        for (int n = 0; n < 16; n++) {
            int x = r.nextInt(68) - 34, z = r.nextInt(56) - 28;
            for (int i = 0; i < 6; i++) {
                if (cells.containsKey(List.of(x + i, z))) continue;
                box(x + i, base + 1, z, x + i, base + 1 + r.nextInt(3), z, r.nextBoolean()
                        ? Blocks.STONE_BRICKS : Blocks.CRACKED_STONE_BRICKS);
            }
        }
        int floor = base - 5;
        crate(-28, -22, floor, 2);
        crate(-24, 19, floor, 2);
        crate(-3, -2, floor, 1);
        crate(2, 1, floor, 2);
        soldiers();
        object(10, 0, -24, floor, -18);
        object(10, 1, 28, floor, 22);
    }

    // Пустынный городок: три улицы, две площади и подземный переход
    private void town() {
        int[][] houses = {{-39, -30, -33, 30, 7}, {-19, -33, -8, -12, 6}, {-19, -2, -9, 13, 5}, {-18, 22, -6, 33, 6},
                {7, -30, 18, -19, 5}, {9, -9, 17, 7, 7}, {7, 18, 19, 31, 5}, {33, -30, 39, 30, 6}};
        for (int[] h : houses) {
            box(h[0], base + 1, h[1], h[2], base + h[4], h[3], Blocks.SANDSTONE);
            box(h[0], base + h[4] + 1, h[1], h[2], base + h[4] + 1, h[3], Blocks.SMOOTH_SANDSTONE);
            box(h[0] + 1, base + h[4] + 1, h[1] + 1, h[2] - 1, base + h[4] + 1, h[3] - 1, Blocks.TERRACOTTA);
            for (int x = h[0] + 2; x < h[2] - 1; x += 4) // окна
                for (int z : new int[]{h[1], h[3]}) box(x, base + 3, z, x + 1, base + 4, z, Blocks.BROWN_TERRACOTTA);
        }
        box(-40, base + 1, -48, -40, base + 6, 48, Blocks.CUT_SANDSTONE);
        box(40, base + 1, -48, 40, base + 6, 48, Blocks.CUT_SANDSTONE);
        // арки над улицами
        for (int[] a : new int[][]{{-32, -20, -20}, {19, 32, 12}, {-8, 8, 26}}) {
            box(a[0], base + 1, a[2], a[0] + 1, base + 5, a[2], Blocks.CUT_SANDSTONE);
            box(a[1] - 1, base + 1, a[2], a[1], base + 5, a[2], Blocks.CUT_SANDSTONE);
            box(a[0], base + 5, a[2], a[1], base + 6, a[2], Blocks.CUT_SANDSTONE);
        }
        path(1, 0, 0, new int[][]{{-26, 24}, {-26, 4}, {-12, -7}, {4, -10}, {24, -13}, {26, -30}},
                SANDBAG, SEWER, SEWER, STONE, SEWER, SANDBAG);
        carve();
        for (int[] c : new int[][]{{-28, -8}, {-24, -26}, {-30, 14}, {-3, -18}, {1, 2}, {3, 14}, {-5, 8},
                {24, 2}, {28, -4}, {22, 24}, {-12, 17}, {12, -15}})
            if (!cells.containsKey(List.of(c[0], c[1]))) crate(c[0], c[1], base + 1, 1 + r.nextInt(2));
        // низкие стенки на площадях
        box(-30, base + 1, -16, -25, base + 1, -16, Blocks.SANDSTONE_WALL);
        box(22, base + 1, 14, 28, base + 1, 14, Blocks.SANDSTONE_WALL);
        soldiers();
        object(10, 0, -28, base + 1, -36);
        object(10, 1, 28, base + 1, 36);
    }
}
