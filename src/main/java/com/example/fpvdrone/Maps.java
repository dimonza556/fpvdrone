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
    public static final String[] NAMES = {"Фронт", "Бункеры", "Пустыня",
            "Городок у моря", "Высотка", "Склады", "Порт", "Карьер", "Базар", "Снежная база", "Лесная застава",
            "Переправа", "Руины храма"};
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
    private int base, level; // level: высота, на которой идёт бой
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
        Block top = switch (map) {
            case 2, 8 -> Blocks.SMOOTH_SANDSTONE;
            case 3 -> Blocks.STONE_BRICKS;
            case 5, 6 -> Blocks.SMOOTH_STONE;
            case 7 -> Blocks.STONE;
            case 9 -> Blocks.SNOW_BLOCK;
            case 10, 11, 12 -> Blocks.GRASS_BLOCK;
            default -> Blocks.COARSE_DIRT;
        };
        m.prepare(top, map == 2 || map == 8 ? Blocks.SANDSTONE : Blocks.DIRT);
        m.level = m.base;
        switch (map) {
            case 0 -> m.front();
            case 1 -> m.bunkers();
            case 2 -> m.town();
            case 3 -> m.seaTown();
            case 4 -> m.tower();
            case 5 -> m.warehouses();
            case 6 -> m.port();
            case 7 -> m.quarry();
            case 8 -> m.bazaar();
            case 9 -> m.snowBase();
            case 10 -> m.outpost();
            case 11 -> m.crossing();
            default -> m.temple();
        }
        War.remember(m.world, m.old, m.units);
        // чтобы игрок не оказался внутри новой карты
        player.teleport(m.world, x + 0.5, m.level + 12, z + 0.5, player.getYaw(), 40);
        player.getAbilities().flying = true;
        player.sendAbilitiesUpdate();
    }

    private void set(int x, int y, int z, Block block) {
        BlockPos p = new BlockPos(cx + x, y, cz + z);
        BlockState s = world.getBlockState(p);
        if (s.isOf(block) || s.hasBlockEntity() || s.isOf(Blocks.BEDROCK)) return;
        old.putIfAbsent(p, s);
        BlockState state = block.getDefaultState();
        if (block instanceof net.minecraft.block.LeavesBlock) state = state.with(net.minecraft.block.LeavesBlock.PERSISTENT, true);
        world.setBlockState(p, state, Block.NOTIFY_LISTENERS);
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
            for (int y = base + 24; y > base; y--) set(x, y, z, Blocks.AIR);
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
            spawn(s, i * 3 - 11, level + 1, side == 0 ? -43 : 43);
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

    // ---------- открытые карты: половины зеркальны, чтобы сторонам было поровну ----------

    private void both(int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        box(x1, level + y1, z1, x2, level + y2, z2, block);
        box(-x2, level + y1, -z2, -x1, level + y2, -z1, block);
    }

    // дом с двумя дверями, окнами и плоской крышей
    private void house(int x1, int z1, int x2, int z2, int h, Block wall, Block roof) {
        both(x1, 1, z1, x2, h, z2, wall);
        both(x1 + 1, 1, z1 + 1, x2 - 1, h - 1, z2 - 1, Blocks.AIR);
        both(x1, h, z1, x2, h, z2, roof);
        int mx = (x1 + x2) / 2, mz = (z1 + z2) / 2;
        both(mx, 1, z1, mx + 1, 3, z1, Blocks.AIR);
        both(x2, 1, mz, x2, 3, mz + 1, Blocks.AIR);
        for (int x = x1 + 2; x < x2 - 1; x += 3) both(x, 2, z2, x, 3, z2, Blocks.AIR);
        for (int z = z1 + 2; z < z2 - 1; z += 3) both(x1, 2, z, x1, 3, z, Blocks.AIR);
    }

    // лестница из блоков: h ступеней в сторону +x (dir = 1) или -x
    private void stairs(int x, int z, int dir, int h, Block block) {
        for (int i = 0; i < h; i++) both(x + i * dir, 1, z, x + i * dir, i + 1, z + 1, block);
    }

    private void cover(Block block, int[]... spots) {
        for (int[] s : spots) {
            both(s[0], 1, s[1], s[0] + 1, 1, s[1] + 1, block);
            if (s.length > 2) both(s[0], 2, s[1], s[0], 2, s[1], block);
        }
    }

    private void walls(Block block, int h) {
        both(-40, 1, -48, -40, h, 48, block);
        both(-40, 1, -48, 40, h, -48, block);
    }

    private void tree(int x, int z, Block log, Block leaves) {
        for (int s = -1; s <= 1; s += 2) {
            box(x * s - 2, level + 4, z * s - 2, x * s + 2, level + 5, z * s + 2, leaves);
            box(x * s - 1, level + 6, z * s - 1, x * s + 1, level + 6, z * s + 1, leaves);
            box(x * s, level + 1, z * s, x * s, level + 5, z * s, log);
        }
    }

    private void seaTown() {
        walls(Blocks.STONE_BRICKS, 5);
        house(-34, -32, -22, -20, 6, Blocks.WHITE_TERRACOTTA, Blocks.BRICKS);
        house(-16, -30, -6, -18, 5, Blocks.YELLOW_TERRACOTTA, Blocks.BRICKS);
        house(12, -31, 24, -21, 7, Blocks.ORANGE_TERRACOTTA, Blocks.BRICKS);
        house(-32, -12, -20, -3, 5, Blocks.PINK_TERRACOTTA, Blocks.BRICKS);
        house(20, -13, 33, -4, 6, Blocks.WHITE_TERRACOTTA, Blocks.BRICKS);
        stairs(-12, -12, -1, 5, Blocks.BRICKS);
        // фонтан на площади
        box(-4, level + 1, -4, 4, level + 1, 4, Blocks.STONE_BRICK_WALL);
        box(-3, level + 1, -3, 3, level + 1, 3, Blocks.AIR);
        box(-3, level, -3, 3, level, 3, Blocks.WATER);
        box(0, level, 0, 0, level + 3, 0, Blocks.QUARTZ_PILLAR);
        cover(Blocks.BARREL, new int[]{-12, -6, 2}, new int[]{8, -9}, new int[]{14, -2}, new int[]{-27, 2, 2});
        tree(17, -10, Blocks.OAK_LOG, Blocks.OAK_LEAVES);
        soldiers();
    }

    private void tower() {
        level = base + 12;
        both(-30, 0, -48, 30, 0, 0, Blocks.SMOOTH_STONE);
        for (int x : new int[]{-30, -10, 9, 29}) for (int z : new int[]{-46, -24, -2})
            both(x, -11, z, x + 1, -1, z + 1, Blocks.IRON_BLOCK);
        // ограждение с проломами: можно упасть
        for (int z = -48; z <= 0; z++) if (Math.floorMod(z, 11) > 2) {
            both(-30, 1, z, -30, 1, z, Blocks.IRON_BARS);
            both(30, 1, z, 30, 1, z, Blocks.IRON_BARS);
        }
        both(-18, 0, -18, -10, 0, -8, Blocks.AIR); // проёмы в перекрытии
        both(-4, 4, -16, 8, 4, -6, Blocks.SPRUCE_PLANKS); // второй ярус
        for (int x : new int[]{-4, 8}) for (int z : new int[]{-16, -6}) both(x, 1, z, x, 3, z, Blocks.IRON_BLOCK);
        stairs(-7, -12, 1, 3, Blocks.SPRUCE_PLANKS);
        cover(Blocks.YELLOW_CONCRETE, new int[]{-22, -28, 2}, new int[]{14, -30, 2}, new int[]{-6, -34},
                new int[]{20, -10, 2}, new int[]{-24, -4}, new int[]{2, -24, 2});
        cover(Blocks.BRICKS, new int[]{8, -36}, new int[]{-16, -36}, new int[]{23, -22});
        // кран
        box(24, level + 1, 0, 24, level + 10, 0, Blocks.YELLOW_CONCRETE);
        box(-6, level + 10, 0, 26, level + 10, 0, Blocks.YELLOW_CONCRETE);
        soldiers();
    }

    private void warehouses() {
        walls(Blocks.GRAY_CONCRETE, 7);
        house(-34, -30, -16, -16, 6, Blocks.LIGHT_GRAY_CONCRETE, Blocks.SMOOTH_STONE);
        house(14, -28, 34, -14, 6, Blocks.BRICKS, Blocks.SMOOTH_STONE);
        house(-10, -14, 8, -5, 5, Blocks.LIGHT_GRAY_CONCRETE, Blocks.SMOOTH_STONE);
        stairs(-9, -24, -1, 6, Blocks.STONE_BRICKS);
        for (int x = -12; x <= 10; x += 7) both(x, 1, -30, x + 3, 2, -28, Blocks.SPRUCE_PLANKS);
        cover(Blocks.BARREL, new int[]{-28, -8, 2}, new int[]{22, -6, 2}, new int[]{-20, 0}, new int[]{30, -36});
        cover(Blocks.SPRUCE_PLANKS, new int[]{-2, -22, 2}, new int[]{14, -2, 2}, new int[]{-32, -38});
        soldiers();
    }

    private void port() {
        walls(Blocks.STONE_BRICKS, 3);
        box(26, level, -34, 39, level, 34, Blocks.WATER);
        box(26, level - 2, -34, 39, level - 1, 34, Blocks.WATER);
        both(20, 1, -3, 39, 1, -1, Blocks.SPRUCE_PLANKS); // пирс
        Block[] colors = {Blocks.RED_CONCRETE, Blocks.BLUE_CONCRETE, Blocks.GREEN_CONCRETE, Blocks.ORANGE_CONCRETE};
        int[][] containers = {{-34, -30, 0}, {-34, -12, 1}, {-22, -34, 2}, {-20, -16, 3}, {-8, -26, 1},
                {4, -32, 0}, {8, -14, 2}, {16, -26, 3}, {-30, -2, 2}, {-6, -8, 3}};
        for (int i = 0; i < containers.length; i++) {
            int[] c = containers[i];
            boolean along = i % 2 == 0;
            int x2 = c[0] + (along ? 3 : 8), z2 = c[1] + (along ? 8 : 3);
            both(c[0], 1, c[1], x2, 3, z2, colors[c[2]]);
            if (i % 3 == 0) both(c[0], 4, c[1], x2, 6, z2, colors[(c[2] + 1) % 4]);
        }
        stairs(-27, -26, -1, 3, Blocks.SPRUCE_PLANKS);
        cover(Blocks.BARREL, new int[]{-14, -4, 2}, new int[]{20, -10}, new int[]{0, -18, 2});
        soldiers();
    }

    private void quarry() {
        walls(Blocks.COBBLESTONE, 6);
        // террасы по бокам: каждая на блок выше
        for (int i = 0; i < 5; i++) both(-39, 1 + i, -34, -20 - i * 4, 1 + i, -4, Blocks.ANDESITE);
        for (int i = 0; i < 3; i++) both(14 + i * 5, 1 + i, -26 + i * 2, 39, 1 + i, -8 - i * 2, Blocks.STONE);
        cover(Blocks.COBBLESTONE, new int[]{-6, -24, 2}, new int[]{4, -14}, new int[]{-14, -10, 2},
                new int[]{8, -34, 2}, new int[]{-10, -34});
        house(20, -38, 30, -31, 4, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_LOG);
        both(-3, 1, -2, 3, 2, -1, Blocks.GRAVEL);
        cover(Blocks.YELLOW_CONCRETE, new int[]{-2, -8, 2});
        soldiers();
    }

    private void bazaar() {
        walls(Blocks.CUT_SANDSTONE, 6);
        house(-36, -30, -24, -18, 5, Blocks.SANDSTONE, Blocks.SMOOTH_SANDSTONE);
        house(24, -32, 36, -20, 7, Blocks.TERRACOTTA, Blocks.SMOOTH_SANDSTONE);
        house(-18, -14, -8, -4, 4, Blocks.SANDSTONE, Blocks.CUT_SANDSTONE);
        // торговые ряды с цветными навесами
        Block[] cloth = {Blocks.RED_WOOL, Blocks.BLUE_WOOL, Blocks.YELLOW_WOOL, Blocks.GREEN_WOOL};
        int i = 0;
        for (int x = -18; x <= 14; x += 10) for (int z = -28; z <= -20; z += 8) {
            for (int px : new int[]{x, x + 5}) for (int pz : new int[]{z, z + 3}) both(px, 1, pz, px, 3, pz, Blocks.OAK_FENCE);
            both(x, 4, z, x + 5, 4, z + 3, cloth[i++ % 4]);
            both(x + 1, 1, z + 1, x + 4, 1, z + 1, Blocks.BARREL);
        }
        for (int x : new int[]{-22, 18}) both(x, 5, -2, x + 4, 5, 0, Blocks.SMOOTH_SANDSTONE); // мостики
        stairs(14, -2, 1, 4, Blocks.SANDSTONE);
        stairs(-13, -2, -1, 4, Blocks.SANDSTONE);
        cover(Blocks.HAY_BLOCK, new int[]{0, -8, 2}, new int[]{28, -8, 2}, new int[]{-30, -6});
        soldiers();
    }

    private void snowBase() {
        walls(Blocks.PACKED_ICE, 5);
        house(-30, -28, -16, -18, 4, Blocks.SNOW_BLOCK, Blocks.BLUE_ICE);
        house(14, -22, 28, -12, 5, Blocks.IRON_BLOCK, Blocks.SMOOTH_STONE);
        house(-8, -10, 6, -3, 4, Blocks.LIGHT_GRAY_CONCRETE, Blocks.SMOOTH_STONE);
        for (int x = -36; x <= 34; x += 14) both(x, 1, -14, x + 5, 1, -14, Blocks.SNOW_BLOCK);
        // вышки для снайперов
        for (int[] t : new int[][]{{-36, -8}, {32, -34}}) {
            for (int px : new int[]{t[0], t[0] + 4}) both(px, 1, t[1], px, 5, t[1], Blocks.SPRUCE_LOG);
            both(t[0], 6, t[1] - 2, t[0] + 4, 6, t[1] + 2, Blocks.SPRUCE_PLANKS);
            stairs(t[0] < 0 ? t[0] + 10 : t[0] - 6, t[1] + 1, t[0] < 0 ? -1 : 1, 6, Blocks.SPRUCE_PLANKS);
        }
        cover(Blocks.PACKED_ICE, new int[]{2, -26, 2}, new int[]{-12, -34}, new int[]{34, -4, 2}, new int[]{-22, -4});
        tree(34, -20, Blocks.SPRUCE_LOG, Blocks.SPRUCE_LEAVES);
        tree(8, -34, Blocks.SPRUCE_LOG, Blocks.SPRUCE_LEAVES);
        soldiers();
    }

    private void outpost() {
        walls(Blocks.SPRUCE_LOG, 4);
        house(-12, -12, -2, -4, 4, Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_PLANKS);
        house(20, -30, 30, -22, 4, Blocks.OAK_PLANKS, Blocks.DARK_OAK_PLANKS);
        for (int i = 0; i < 26; i++) {
            int x = 5 + r.nextInt(31), z = 6 + r.nextInt(26);
            if (x >= 18 && x <= 32 && z >= 20 && z <= 32) continue; // не сажаем внутри дома
            tree(r.nextBoolean() ? x : -x, -z, Blocks.OAK_LOG, Blocks.OAK_LEAVES);
        }
        for (int x = -24; x <= 20; x += 11) both(x, 1, -18, x + 4, 1, -18, Blocks.MOSSY_COBBLESTONE_WALL);
        cover(Blocks.MOSSY_COBBLESTONE, new int[]{8, -6, 2}, new int[]{-28, -28, 2}, new int[]{2, -30}, new int[]{26, -4});
        soldiers();
    }

    private void crossing() {
        walls(Blocks.STONE_BRICKS, 4);
        box(-39, level - 2, -6, 39, level, 6, Blocks.WATER); // река
        for (int x : new int[]{-30, -3, 24}) { // три моста
            int w = x == -3 ? 6 : 4;
            box(x, level, -7, x + w, level, 7, Blocks.SPRUCE_PLANKS);
            box(x, level + 1, -6, x, level + 1, 6, Blocks.OAK_FENCE);
            box(x + w, level + 1, -6, x + w, level + 1, 6, Blocks.OAK_FENCE);
        }
        house(-20, -28, -8, -18, 5, Blocks.STONE_BRICKS, Blocks.DARK_OAK_PLANKS);
        house(10, -24, 20, -14, 4, Blocks.OAK_PLANKS, Blocks.DARK_OAK_PLANKS);
        for (int x = -36; x <= 32; x += 9) both(x, 1, -10, x + 3, 1, -10, Blocks.SANDSTONE_WALL);
        cover(Blocks.HAY_BLOCK, new int[]{0, -20, 2}, new int[]{30, -26, 2}, new int[]{-32, -18}, new int[]{-2, -34});
        tree(33, -16, Blocks.OAK_LOG, Blocks.OAK_LEAVES);
        soldiers();
    }

    private void temple() {
        walls(Blocks.MOSSY_STONE_BRICKS, 5);
        // ступенчатая площадка в центре и колоннады
        for (int i = 0; i < 4; i++)
            box(-12 + i * 2, level + 1 + i, -10 + i * 2, 12 - i * 2, level + 1 + i, 10 - i * 2, Blocks.STONE_BRICKS);
        for (int x : new int[]{-4, 4}) for (int z : new int[]{-2, 2})
            box(x, level + 5, z, x, level + 8, z, Blocks.CHISELED_STONE_BRICKS);
        box(-5, level + 9, -3, 5, level + 9, 3, Blocks.MOSSY_STONE_BRICKS);
        for (int z = -30; z <= -12; z += 6) for (int x : new int[]{-26, -18, 18, 26}) {
            both(x, 1, z, x + 1, 3 + r.nextInt(4), z + 1, Blocks.STONE_BRICKS);
        }
        house(-8, -32, 8, -22, 5, Blocks.CRACKED_STONE_BRICKS, Blocks.MOSSY_STONE_BRICKS);
        cover(Blocks.MOSSY_COBBLESTONE, new int[]{32, -6, 2}, new int[]{-34, -20, 2}, new int[]{-16, -4},
                new int[]{12, -36});
        tree(34, -34, Blocks.JUNGLE_LOG, Blocks.JUNGLE_LEAVES);
        soldiers();
    }
}
