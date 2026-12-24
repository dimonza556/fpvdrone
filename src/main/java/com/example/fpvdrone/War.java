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
    public static final Identifier BUILD = DroneMod.id("build"), UNDO = DroneMod.id("undo");
    public static final int TRENCH = 0, WIRE = 1, BUNKER = 2, NEST = 3, RED = 4, BLUE = 5, OBJ_RED = 6, OBJ_BLUE = 7;

    public static final Item RIFLE = Registry.register(Registries.ITEM, DroneMod.id("rifle"),
            new Item(new Item.Settings().maxCount(1)));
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

    static void init() {
        FabricDefaultAttributeRegistry.register(SOLDIER, SoldierEntity.attributes());
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(g -> {
            g.add(TABLET);
            g.add(RECON_ITEM);
            g.add(RIFLE);
            g.add(WIRE_ITEM);
        });

        ServerPlayNetworking.registerGlobalReceiver(BUILD, (server, player, handler, buf, sender) -> {
            int n = Math.min(buf.readInt(), 300);
            List<int[]> plan = new ArrayList<>();
            for (int i = 0; i < n; i++) plan.add(buf.readIntArray(5));
            server.execute(() -> {
                if (!player.isCreative()) return; // только в творческом режиме
                plan.removeIf(p -> Math.abs(p[1] - player.getBlockX()) > 120 || Math.abs(p[2] - player.getBlockZ()) > 120
                        || Math.abs(p[3] - player.getBlockX()) > 120 || Math.abs(p[4] - player.getBlockZ()) > 120);
                new Builder(player.getServerWorld()).build(plan);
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
        private final ServerWorld world;
        private final LinkedHashMap<BlockPos, BlockState> old = new LinkedHashMap<>();
        private final Map<Long, Integer> heights = new HashMap<>();

        Builder(ServerWorld world) { this.world = world; }

        // высота земли до начала стройки
        private int ground(int x, int z) {
            return heights.computeIfAbsent(BlockPos.asLong(x, 0, z),
                    k -> world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z) - 1);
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
            // клетки пола -> вид окопа
            Map<List<Integer>, Defs.Trench> floor = new LinkedHashMap<>();
            Map<List<Integer>, Integer> floorY = new HashMap<>();
            for (int[] p : plan) if (p[0] % 16 == TRENCH) {
                Defs.Trench t = Defs.TRENCHES[Math.floorMod(p[0] / 16, Defs.TRENCHES.length)];
                for (int[] c : line(p))
                    for (int i = 0; i < t.width(); i++)
                        for (int j = 0; j < t.width(); j++) floor.put(List.of(c[0] + i, c[1] + j), t);
            }
            floor.forEach((c, t) -> {
                int x = c.get(0), z = c.get(1), y = ground(x, z), bottom = y - t.depth();
                boolean light = Math.floorMod(x, 5) == 0 && Math.floorMod(z, 5) == 0;
                set(x, bottom, z, t.roof() != null && light ? Blocks.GLOWSTONE : t.floor());
                int ceil = t.roof() == null ? y + 2 : y - t.soil();
                for (int yy = bottom + 1; yy < ceil; yy++) set(x, yy, z, Blocks.AIR);
                if (t.roof() != null) set(x, ceil, z, t.roof());
                floorY.put(c, bottom + 1);
                // выходы: ступенька в мелких, леса в глубоких
                if (Math.floorMod(x * 3 + z, 17) == 0) {
                    if (t.depth() == 2) set(x, bottom + 1, z, Blocks.SPRUCE_SLAB);
                    else for (int yy = bottom + 1; yy <= y; yy++) set(x, yy, z, Blocks.SCAFFOLDING);
                }
            });
            floor.forEach((c, t) -> {
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int x = c.get(0) + d[0], z = c.get(1) + d[1];
                    if (floor.containsKey(List.of(x, z))) continue;
                    int y = ground(x, z);
                    for (int yy = y - t.depth() + 1; yy <= y; yy++) set(x, yy, z, t.wall());
                    if (t.parapet() != null && Math.floorMod(x + z, 3) != 0) set(x, y + 1, z, t.parapet());
                }
            });
            for (int[] p : plan) {
                int x = p[1], z = p[2], tool = p[0] % 16;
                if (tool == WIRE) for (int[] c : line(p)) set(c[0], ground(c[0], c[1]) + 1, c[1], WIRE_BLOCK);
                if (tool == BUNKER) {
                    int v = p[0] / 16;
                    bunker(x, ground(x, z), z, v == 0 ? 2 : 4, v == 2 ? 3 : 0);
                }
                if (tool == NEST) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 1; dz++)
                    if (Math.abs(dx) == 2 || dz == -2)
                        set(x + dx, ground(x + dx, z + dz) + 1, z + dz, Blocks.SANDSTONE_WALL);
            }
            List<Entity> units = new ArrayList<>();
            for (int[] p : plan) {
                int tool = p[0] % 16;
                if (tool < RED) continue;
                Integer fy = floorY.get(List.of(p[1], p[2]));
                int y = fy != null ? fy : world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, p[1], p[2]);
                Entity e;
                if (tool == RED || tool == BLUE) {
                    SoldierEntity s = new SoldierEntity(SOLDIER, world);
                    s.setSide(tool == RED ? 0 : 1);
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

        // r = половина размера, soil = земля над крышей
        private void bunker(int x, int y, int z, int r, int soil) {
            int top = y + 1 - soil, bottom = top - 3;
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                boolean wall = Math.abs(dx) == r || Math.abs(dz) == r;
                set(x + dx, bottom, z + dz, Blocks.SPRUCE_PLANKS);
                for (int yy = bottom + 1; yy < top; yy++)
                    set(x + dx, yy, z + dz, wall ? Blocks.SPRUCE_PLANKS : Blocks.AIR);
                set(x + dx, top, z + dz, Blocks.SPRUCE_LOG);
            }
            set(x, bottom, z, Blocks.GLOWSTONE);
            for (int yy = bottom + 1; yy <= y + 1; yy++) set(x + 1, yy, z + 1, Blocks.SCAFFOLDING);
        }
    }
}
