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
    public static final int TRENCH = 0, WIRE = 1, BUNKER = 2, NEST = 3, RED = 4, BLUE = 5;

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
            // все окопы копаем вместе, чтобы стенки не перегораживали проход
            Set<List<Integer>> floor = new LinkedHashSet<>();
            for (int[] p : plan) if (p[0] == TRENCH) for (int[] c : line(p)) {
                floor.add(List.of(c[0], c[1]));
                floor.add(List.of(c[0] + 1, c[1]));
                floor.add(List.of(c[0], c[1] + 1));
            }
            for (var c : floor) {
                int x = c.get(0), z = c.get(1), y = ground(x, z);
                set(x, y - 2, z, Blocks.SPRUCE_PLANKS);
                for (int dy = -1; dy <= 1; dy++) set(x, y + dy, z, Blocks.AIR);
                if (Math.floorMod(x + z, 9) == 0) set(x, y - 1, z, Blocks.SPRUCE_SLAB); // ступенька
            }
            for (var c : floor) for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int x = c.get(0) + d[0], z = c.get(1) + d[1];
                if (floor.contains(List.of(x, z))) continue;
                int y = ground(x, z);
                set(x, y - 1, z, Blocks.SPRUCE_PLANKS);
                set(x, y, z, Blocks.SPRUCE_PLANKS);
                if (Math.floorMod(x + z, 3) != 0) set(x, y + 1, z, Blocks.SMOOTH_SANDSTONE_SLAB);
            }
            for (int[] p : plan) {
                int x = p[1], z = p[2];
                if (p[0] == WIRE) for (int[] c : line(p)) set(c[0], ground(c[0], c[1]) + 1, c[1], WIRE_BLOCK);
                if (p[0] == BUNKER) bunker(x, ground(x, z), z);
                if (p[0] == NEST) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 1; dz++)
                    if (Math.abs(dx) == 2 || dz == -2)
                        set(x + dx, ground(x + dx, z + dz) + 1, z + dz, Blocks.SANDSTONE_WALL);
            }
            List<Entity> units = new ArrayList<>();
            for (int[] p : plan) {
                if (p[0] != RED && p[0] != BLUE) continue;
                SoldierEntity s = new SoldierEntity(SOLDIER, world);
                int y = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, p[1], p[2]);
                s.refreshPositionAndAngles(p[1] + 0.5, y, p[2] + 0.5, 0, 0);
                s.setSide(p[0] == RED ? 0 : 1);
                world.spawnEntity(s);
                units.add(s);
            }
            HISTORY.push(new Undo(world, old, units));
        }

        private void bunker(int x, int y, int z) {
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                boolean wall = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                set(x + dx, y - 2, z + dz, Blocks.SPRUCE_PLANKS);
                for (int dy = -1; dy <= 0; dy++) set(x + dx, y + dy, z + dz, wall ? Blocks.SPRUCE_PLANKS : Blocks.AIR);
                set(x + dx, y + 1, z + dz, Blocks.SPRUCE_LOG);
            }
            // выход наверх по двум ступеням
            set(x + 1, y - 1, z, Blocks.SPRUCE_PLANKS);
            set(x + 1, y - 1, z + 1, Blocks.SPRUCE_PLANKS);
            set(x + 1, y, z + 1, Blocks.SPRUCE_PLANKS);
            set(x + 1, y + 1, z, Blocks.AIR);
            set(x + 1, y + 1, z + 1, Blocks.AIR);
        }
    }
}
