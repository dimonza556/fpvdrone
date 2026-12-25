package com.example.fpvdrone;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.block.*;
import net.minecraft.entity.*;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;

import java.util.*;

// Планшет командира: строит план, присланный с карты
public class War {
    public static final Identifier BUILD = DroneMod.id("build"), UNDO = DroneMod.id("undo"), MAP = DroneMod.id("map");
    public static final int TRENCH = 0, WIRE = 1, BUNKER = 2, NEST = 3, RED = 4, BLUE = 5, OBJ_RED = 6, OBJ_BLUE = 7, AUTO = 8;
    private static final List<Item> PLACEABLE = new ArrayList<>();

    static void place(net.minecraft.server.network.ServerPlayerEntity player, BlockPos pos, int code) {
        Builder b = new Builder(player.getServerWorld());
        if (code % 16 >= RED) b.forcedY = pos.getY();
        b.build(List.of(new int[]{code, pos.getX(), pos.getZ(), pos.getX(), pos.getZ()}));
    }

    private static void item(String id, int code, String title) {
        PLACEABLE.add(Registry.register(Registries.ITEM, DroneMod.id(id), new PlaceItem(code, title)));
    }

    private static void items() {
        for (int r = 0; r < Defs.ROLES.length; r++) {
            item("egg_red_" + r, RED + 16 * r, "Яйцо: " + Defs.ROLES[r] + " (красные)");
            item("egg_blue_" + r, BLUE + 16 * r, "Яйцо: " + Defs.ROLES[r] + " (синие)");
        }
        for (int i = 0; i < Defs.RECON; i++) item("obj_" + i, OBJ_RED + 16 * i, Defs.OBJECTS[i].name());
        for (int i = 0; i < Defs.BUNKERS.length; i++) item("bunker_" + i, BUNKER + 16 * i, "Бункер: " + Defs.BUNKERS[i]);
        item("nest", NEST, "Пулемётное гнездо");
        Registry.register(Registries.ITEM_GROUP, DroneMod.id("war"), net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup
                .builder().icon(() -> new ItemStack(TABLET)).displayName(net.minecraft.text.Text.literal("FPV Война"))
                .entries((context, entries) -> {
                    for (Item i : new Item[]{DroneMod.DRONE, DroneMod.RACER, DroneMod.CARGO, DroneMod.SCOUT,
                            DroneMod.ANTITANK, DroneMod.BOMBER, JAMMER, ATGM, DroneMod.HELMET, RIFLE, SNIPER, GRENADE, TABLET, RECON_ITEM, WIRE_ITEM, DroneMod.GATE_ITEM}) entries.add(i);
                    PLACEABLE.forEach(entries::add);
                }).build());
    }

    public static final Item RIFLE = Registry.register(Registries.ITEM, DroneMod.id("rifle"),
            new RifleItem(new Item.Settings().maxCount(1)));
    public static final Item GRENADE = Registry.register(Registries.ITEM, DroneMod.id("grenade"),
            new GrenadeItem(new Item.Settings().maxCount(16)));
    public static final EntityType<GrenadeEntity> GRENADE_ENTITY = Registry.register(Registries.ENTITY_TYPE,
            DroneMod.id("grenade"), FabricEntityTypeBuilder.<GrenadeEntity>create(SpawnGroup.MISC, GrenadeEntity::new)
                    .dimensions(EntityDimensions.fixed(0.25f, 0.25f)).trackRangeChunks(4).trackedUpdateRate(10).build());
    public static final Item SNIPER = Registry.register(Registries.ITEM, DroneMod.id("sniper"),
            new SniperItem(new Item.Settings().maxCount(1)));
    public static final Item JAMMER = Registry.register(Registries.ITEM, DroneMod.id("jammer"),
            new JammerItem(new Item.Settings().maxCount(1)));
    public static final Item ATGM = Registry.register(Registries.ITEM, DroneMod.id("atgm"),
            new AtgmItem(new Item.Settings().maxCount(1)));
    public static final EntityType<MissileEntity> MISSILE_ENTITY = Registry.register(Registries.ENTITY_TYPE,
            DroneMod.id("missile"), FabricEntityTypeBuilder.<MissileEntity>create(SpawnGroup.MISC, MissileEntity::new)
                    .dimensions(EntityDimensions.fixed(0.3f, 0.3f)).trackRangeChunks(10).trackedUpdateRate(1).build());
    public static final EntityType<TargetEntity> TARGET = Registry.register(Registries.ENTITY_TYPE,
            DroneMod.id("target"), FabricEntityTypeBuilder.<TargetEntity>create(SpawnGroup.MISC, TargetEntity::new)
                    .dimensions(EntityDimensions.changing(1f, 1f)).trackRangeChunks(10).trackedUpdateRate(1).build());
    public static final Item RECON_ITEM = Registry.register(Registries.ITEM, DroneMod.id("recon"),
            new Item(new Item.Settings().maxCount(16)) {
                @Override
                public net.minecraft.util.ActionResult useOnBlock(ItemUsageContext ctx) {
                    var world = ctx.getWorld();
                    if (!world.isClient) {
                        BlockPos p = ctx.getBlockPos().offset(ctx.getSide());
                        TargetEntity t = new TargetEntity(TARGET, world);
                        t.setup(Defs.RECON, 0);
                        t.refreshPositionAndAngles(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0, 0);
                        world.spawnEntity(t);
                        ctx.getStack().decrement(1);
                    }
                    return net.minecraft.util.ActionResult.success(world.isClient);
                }
            });

    public static final Item TABLET = Registry.register(Registries.ITEM, DroneMod.id("tablet"),
            new Item(new Item.Settings().maxCount(1)));
    public static final Block WIRE_BLOCK = Registry.register(Registries.BLOCK, DroneMod.id("wire"),
            new WireBlock(AbstractBlock.Settings.create().noCollision().nonOpaque().strength(1f)));
    public static final Item WIRE_ITEM = Registry.register(Registries.ITEM, DroneMod.id("wire"),
            new BlockItem(WIRE_BLOCK, new Item.Settings()));
    public static final EntityType<SoldierEntity> SOLDIER = Registry.register(Registries.ENTITY_TYPE,
            DroneMod.id("soldier"), FabricEntityTypeBuilder.<SoldierEntity>create(SpawnGroup.MISC, SoldierEntity::new)
                    .dimensions(EntityDimensions.fixed(0.6f, 1.95f)).trackRangeChunks(8).build());

    // для отмены (в пределах одного запуска игры)
    private static final Deque<Undo> HISTORY = new ArrayDeque<>();

    private record Undo(ServerWorld world, LinkedHashMap<BlockPos, BlockState> blocks, List<Entity> units) {}

    static void remember(ServerWorld world, LinkedHashMap<BlockPos, BlockState> blocks, List<Entity> units) {
        HISTORY.push(new Undo(world, blocks, units));
    }

    static void init() {
        KillFeed.init();
        Gun.init();
        Combat.init();
        Vehicles.init();
        Battle.init();
        items();
        FabricDefaultAttributeRegistry.register(SOLDIER, SoldierEntity.attributes());
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(g -> {
            g.add(TABLET);
            g.add(RECON_ITEM);
            g.add(RIFLE);
            g.add(SNIPER);
            g.add(ATGM);
            g.add(GRENADE);
            g.add(WIRE_ITEM);
        });

        ServerPlayNetworking.registerGlobalReceiver(BUILD, (server, player, handler, buf, sender) -> {
            int n = Math.min(buf.readInt(), 600);
            List<int[]> plan = new ArrayList<>();
            for (int i = 0; i < n; i++) plan.add(buf.readIntArray(5));
            server.execute(() -> {
                if (!player.isCreative()) return; // только в творческом режиме
                plan.removeIf(p -> Math.abs(p[1] - player.getBlockX()) > 120 || Math.abs(p[2] - player.getBlockZ()) > 120
                        || Math.abs(p[3] - player.getBlockX()) > 120 || Math.abs(p[4] - player.getBlockZ()) > 120);
                new Builder(player.getServerWorld()).build(plan);
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(MAP, (server, player, handler, buf, sender) -> {
            int map = buf.readInt(), x = buf.readInt(), z = buf.readInt();
            server.execute(() -> {
                if (!player.isCreative() || map < 0 || map >= Maps.NAMES.length
                        || Math.abs(x - player.getBlockX()) > 16 || Math.abs(z - player.getBlockZ()) > 16) return;
                Maps.build(player, map, x, z);
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(UNDO, (server, player, handler, buf, sender) -> server.execute(() -> {
            if (!player.isCreative() || HISTORY.isEmpty()) return;
            Undo u = HISTORY.pop();
            u.units.forEach(Entity::discard);
            List<BlockPos> keys = new ArrayList<>(u.blocks.keySet());
            Collections.reverse(keys);
            keys.forEach(p -> u.world.setBlockState(p, u.blocks.get(p), Block.NOTIFY_LISTENERS));
        }));
    }

    private static class Builder {
        Integer forcedY;
        private final ServerWorld world;
        private final LinkedHashMap<BlockPos, BlockState> old = new LinkedHashMap<>();
        private final Map<Long, Integer> heights = new HashMap<>();

        Builder(ServerWorld world) { this.world = world; }

        // высота земли до начала стройки
        private int ground(int x, int z) {
            return heights.computeIfAbsent(BlockPos.asLong(x, 0, z),
                    k -> {
                int y = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
                while (y > world.getBottomY() && world.getBlockState(new BlockPos(x, y, z))
                        .isIn(net.minecraft.registry.tag.BlockTags.LOGS)) y--;
                return y;
            });
        }

        private void set(int x, int y, int z, Block block) {
            BlockPos p = new BlockPos(x, y, z);
            BlockState s = world.getBlockState(p);
            if (s.hasBlockEntity() || s.isOf(Blocks.BEDROCK)) return; // сундуки не трогаем
            old.putIfAbsent(p, s);
            world.setBlockState(p, block.getDefaultState(), Block.NOTIFY_LISTENERS);
        }

        private static List<int[]> line(int[] p) {
            int n = Math.max(1, Math.max(Math.abs(p[3] - p[1]), Math.abs(p[4] - p[2])));
            List<int[]> out = new ArrayList<>();
            for (int i = 0; i <= n; i++) out.add(new int[]{
                    p[1] + Math.round((p[3] - p[1]) * i / (float) n),
                    p[2] + Math.round((p[4] - p[2]) * i / (float) n)});
            return out;
        }

        void build(List<int[]> plan) {
            Map<List<Integer>, Integer> floorY = dig(plan);
            for (int[] p : plan) {
                int x = p[1], z = p[2], tool = p[0] % 16;
                if (tool == WIRE) for (int[] c : line(p))
                    if (!floorY.containsKey(List.of(c[0], c[1]))) set(c[0], ground(c[0], c[1]) + 1, c[1], WIRE_BLOCK);
                if (tool == NEST) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 1; dz++)
                    if ((Math.abs(dx) == 2 || dz == -2) && !floorY.containsKey(List.of(x + dx, z + dz)))
                        set(x + dx, ground(x + dx, z + dz) + 1, z + dz, Blocks.SANDSTONE_WALL);
            }
            List<Entity> units = new ArrayList<>();
            for (int[] p : plan) {
                int tool = p[0] % 16;
                if (tool < RED || tool == AUTO) continue;
                Integer fy = forcedY != null ? forcedY : floorY.get(List.of(p[1], p[2]));
                int y = fy != null ? fy : world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, p[1], p[2]);
                Entity e;
                if (tool == RED || tool == BLUE) {
                    SoldierEntity s = new SoldierEntity(SOLDIER, world);
                    s.setSide(tool == RED ? 0 : 1);
                    s.setRole(p[0] / 16);
                    e = s;
                } else {
                    TargetEntity t = new TargetEntity(TARGET, world);
                    t.setup(p[0] / 16, tool == OBJ_RED ? 0 : 1);
                    e = t;
                }
                e.refreshPositionAndAngles(p[1] + 0.5, y, p[2] + 0.5, 0, 0);
                world.spawnEntity(e);
                units.add(e);
            }
            HISTORY.push(new Undo(world, old, units));
        }

        private static class Cell {
            int floor = Integer.MAX_VALUE; // блок пола
            Defs.Trench style;
            boolean roof;
        }

        private final Map<List<Integer>, Cell> cells = new LinkedHashMap<>();

        /*
         * Все окопы и бункеры роются вместе. Правило стыков: пол соседних клеток
         * отличается не больше чем на блок, а над полом всегда 3 блока воздуха,
         * чтобы можно было запрыгнуть на ступеньку даже под крышей.
         */
        private Map<List<Integer>, Integer> dig(List<int[]> plan) {
            // соединённые отрезки складываем в цельные линии
            List<List<int[]>> paths = new ArrayList<>();
            List<Integer> codes = new ArrayList<>();
            int[] last = null;
            for (int[] p : plan) {
                if (p[0] % 16 != TRENCH && p[0] % 16 != AUTO) continue;
                if (last == null || last[0] != p[0] || last[3] != p[1] || last[4] != p[2]) {
                    paths.add(new ArrayList<>());
                    codes.add(p[0]);
                }
                List<int[]> path = paths.get(paths.size() - 1);
                List<int[]> points = line(p);
                path.addAll(path.isEmpty() ? points : points.subList(1, points.size()));
                last = p;
            }
            for (int k = 0; k < paths.size(); k++) {
                int code = codes.get(k);
                trench(paths.get(k), code % 16 == AUTO ? null
                        : Defs.TRENCHES[Math.floorMod(code / 16, Defs.TRENCHES.length)]);
            }
            for (int[] p : plan) if (p[0] % 16 == BUNKER) bunker(p[1], p[2], p[0] / 16);

            relax();

            Map<List<Integer>, Integer> floorY = new HashMap<>();
            cells.forEach((c, cell) -> {
                int x = c.get(0), z = c.get(1), y = ground(x, z), bottom = cell.floor;
                Defs.Trench t = cell.style;
                boolean roofed = cell.roof && bottom + 4 <= y;
                int ceil = roofed ? Math.max(bottom + 4, y - t.soil()) : Math.max(y + 2, bottom + 4);
                boolean light = roofed && Math.floorMod(x, 4) == 0 && Math.floorMod(z, 4) == 0;
                set(x, bottom, z, light ? Blocks.GLOWSTONE : t.floor());
                for (int yy = bottom + 1; yy < ceil; yy++) set(x, yy, z, Blocks.AIR);
                if (roofed) set(x, ceil, z, t.roof());
                floorY.put(c, bottom + 1);
            });
            cells.forEach((c, cell) -> {
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int x = c.get(0) + d[0], z = c.get(1) + d[1];
                    if (cells.containsKey(List.of(x, z))) continue;
                    int y = ground(x, z);
                    for (int yy = cell.floor + 1; yy <= y; yy++) set(x, yy, z, cell.style.wall());
                    if (!cell.roof && cell.style.parapet() != null && Math.floorMod(x + z, 3) != 0)
                        set(x, y + 1, z, cell.style.parapet());
                }
            });
            return floorY;
        }

        // style == null: автоокоп, сам чередует открытые, крытые и подземные участки
        private void trench(List<int[]> path, Defs.Trench style) {
            int n = path.size();
            int[] floor = new int[n];
            Defs.Trench[] styles = new Defs.Trench[n];
            for (int i = 0; i < n; i++) {
                int f = i % 48;
                styles[i] = style != null ? style
                        : Defs.TRENCHES[f < 18 ? 0 : f < 30 ? 3 : f < 36 ? 0 : 4];
                int depth = Math.min(styles[i].depth(), Math.min(i + 1, n - i)); // пологие входы на концах
                floor[i] = ground(path.get(i)[0], path.get(i)[1]) - depth;
            }
            for (int i = 1; i < n; i++) floor[i] = Math.min(floor[i], floor[i - 1] + 1);
            for (int i = n - 2; i >= 0; i--) floor[i] = Math.min(floor[i], floor[i + 1] + 1);
            for (int i = 0; i < n; i++) {
                int w = Math.max(3, styles[i].width()), from = -(w - 1) / 2;
                for (int dx = from; dx < from + w; dx++) for (int dz = from; dz < from + w; dz++)
                    mark(path.get(i)[0] + dx, path.get(i)[1] + dz, floor[i], styles[i]);
            }
        }

        // бункер: комната под крышей и пологий вход с южной стороны
        private void bunker(int x, int z, int kind) {
            int r = kind == 0 ? 2 : 3;
            Defs.Trench style = Defs.TRENCHES[kind == 2 ? 4 : 3];
            int floor = ground(x, z) - style.depth();
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) mark(x + dx, z + dz, floor, style);
            List<int[]> entrance = new ArrayList<>();
            for (int i = 0; i <= style.depth() + 2; i++) entrance.add(new int[]{x, z + r + 1 + i});
            for (int i = 0; i < entrance.size(); i++) {
                int[] p = entrance.get(i);
                int depth = Math.max(1, style.depth() - i);
                for (int dx = -1; dx <= 1; dx++)
                    mark(p[0] + dx, p[1], Math.min(floor + i, ground(p[0], p[1]) - depth), Defs.TRENCHES[0]);
            }
        }

        private void mark(int x, int z, int floor, Defs.Trench style) {
            Cell c = cells.computeIfAbsent(List.of(x, z), k -> new Cell());
            c.floor = Math.min(c.floor, floor);
            if (c.style == null || style.roof() != null) c.style = style;
            c.roof |= style.roof() != null;
        }

        // выравниваем стыки: слишком высокие клетки опускаем, пока перепады не станут по 1 блоку
        private void relax() {
            Deque<List<Integer>> queue = new ArrayDeque<>(cells.keySet());
            while (!queue.isEmpty()) {
                List<Integer> c = queue.poll();
                int floor = cells.get(c).floor;
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    List<Integer> key = List.of(c.get(0) + d[0], c.get(1) + d[1]);
                    Cell n = cells.get(key);
                    if (n != null && n.floor > floor + 1) {
                        n.floor = floor + 1;
                        queue.add(key);
                    }
                }
            }
        }
    }
}
