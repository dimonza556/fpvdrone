package com.example.fpvdrone;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.Heightmap;

import java.util.*;

// Бой: стороны, очки, подкрепления, бот-командир и приказы
public class Battle {
    public static final Identifier START = DroneMod.id("start"), STOP = DroneMod.id("stop"),
            SIDE = DroneMod.id("side"), ORDER = DroneMod.id("order"), STATE = DroneMod.id("state");
    // команды приказа
    public static final int MOVE = 0, HOLD = 1, FOLLOW = 2;
    private static final Map<UUID, Integer> TEAMS = new HashMap<>();
    private static final int[] tickets = new int[2];
    private static boolean active, bot;
    private static ServerWorld world;
    private static int cx, cz, ticks;
    private static UUID starter;

    public static int team(PlayerEntity p) { return TEAMS.getOrDefault(p.getUuid(), 1); }

    static void init() {
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
            active = false;
            world = null;
            TEAMS.clear();
        });
        ServerPlayNetworking.registerGlobalReceiver(SIDE, (server, player, handler, buf, sender) -> server.execute(() -> {
            if (active) return;
            TEAMS.put(player.getUuid(), 1 - team(player));
            sync(server);
        }));
        ServerPlayNetworking.registerGlobalReceiver(START, (server, player, handler, buf, sender) -> {
            boolean vsBot = buf.readBoolean();
            int x = buf.readInt(), z = buf.readInt();
            server.execute(() -> {
                if (!player.isCreative() || active) return;
                start(server, player, vsBot, x, z);
            });
        });
        ServerPlayNetworking.registerGlobalReceiver(STOP, (server, player, handler, buf, sender) -> server.execute(() -> {
            if (active && player.getUuid().equals(starter)) finish(server, "Бой остановлен");
        }));
        ServerPlayNetworking.registerGlobalReceiver(ORDER, (server, player, handler, buf, sender) -> {
            int command = buf.readInt(), x = buf.readInt(), z = buf.readInt();
            int[] ids = buf.readIntArray(100);
            server.execute(() -> {
                int i = 0;
                for (int id : ids) {
                    if (!(player.getWorld().getEntityById(id) instanceof SoldierEntity s)
                            || s.side() != team(player)) continue;
                    // строем по 4 в ряд, чтобы не толкаться в одной точке
                    BlockPos goal = new BlockPos(x + (i % 4) * 2 - 3, 0, z + (i / 4) * 2);
                    s.command(command, goal);
                    i++;
                }
            });
        });
        ServerTickEvents.END_SERVER_TICK.register(Battle::tick);
    }

    private static void start(MinecraftServer server, ServerPlayerEntity host, boolean vsBot, int x, int z) {
        active = true;
        bot = vsBot;
        world = host.getServerWorld();
        starter = host.getUuid();
        cx = x;
        cz = z;
        ticks = 0;
        tickets[0] = tickets[1] = 40;
        server.setDifficulty(Difficulty.NORMAL, true);
        if (vsBot) TEAMS.put(host.getUuid(), 1);
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            BlockPos base = base(team(p), 0);
            p.teleport(world, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, team(p) == 0 ? 0 : 180, 0);
            p.changeGameMode(GameMode.SURVIVAL);
            for (Item item : new Item[]{War.RIFLE, War.SNIPER, War.TABLET, DroneMod.HELMET, DroneMod.DRONE, DroneMod.DRONE, DroneMod.DRONE})
                p.getInventory().insertStack(new ItemStack(item));
            p.getInventory().insertStack(new ItemStack(War.GRENADE, 4));
        }
        say(server, vsBot ? "Бой против бота начался! Ты за синих" : "Бой начался!");
        sync(server);
    }

    private static BlockPos base(int side, int dx) {
        int x = cx + dx, z = cz + (side == 0 ? -38 : 38);
        world.getChunk(x >> 4, z >> 4);
        return new BlockPos(x, world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z), z);
    }

    private static void tick(MinecraftServer server) {
        if (!active) return;
        ticks++;
        Box area = new Box(cx - 80, -64, cz - 80, cx + 80, 320, cz + 80);
        // подкрепления раз в 30 секунд
        if (ticks % 600 == 0) for (int side = 0; side < 2; side++) {
            int s = side;
            int alive = world.getEntitiesByClass(SoldierEntity.class, area, e -> e.side() == s && e.isAlive()).size();
            for (int i = 0; i < Math.min(4, 16 - alive); i++) {
                SoldierEntity soldier = new SoldierEntity(War.SOLDIER, world);
                BlockPos p = base(side, i * 3 - 5);
                soldier.refreshPositionAndAngles(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0, 0);
                soldier.setSide(side);
                soldier.setRole(world.random.nextInt(Defs.ROLES.length));
                world.spawnEntity(soldier);
            }
        }
        // бот-командир за красных: раз в 15 секунд отправляет отряд в атаку
        if (bot && ticks % 300 == 100) {
            List<Entity> targets = new ArrayList<>(world.getEntitiesByClass(SoldierEntity.class, area,
                    e -> e.side() == 1 && e.isAlive()));
            world.getPlayers().stream().filter(p -> team(p) == 1 && p.isAlive()).forEach(targets::add);
            if (targets.isEmpty()) return;
            Entity t = targets.get(world.random.nextInt(targets.size()));
            List<SoldierEntity> squad = new ArrayList<>(world.getEntitiesByClass(SoldierEntity.class, area,
                    e -> e.side() == 0 && e.isAlive() && !e.hasOrder()));
            Collections.shuffle(squad);
            for (int i = 0; i < Math.min(5, squad.size()); i++)
                squad.get(i).command(MOVE, t.getBlockPos().add(i * 2 - 4, 0, 0));
        }
    }

    // вызывается из ленты убийств
    static void death(Entity victim) {
        if (!active) return;
        int side = victim instanceof SoldierEntity s ? s.side() : victim instanceof PlayerEntity p ? team(p) : -1;
        if (side < 0) return;
        tickets[side]--;
        MinecraftServer server = world.getServer();
        if (tickets[side] <= 0) finish(server, side == 0 ? "ПОБЕДА СИНИХ!" : "ПОБЕДА КРАСНЫХ!");
        else sync(server);
    }

    private static void finish(MinecraftServer server, String message) {
        active = false;
        say(server, message);
        ServerPlayerEntity host = server.getPlayerManager().getPlayer(starter);
        if (host != null) host.changeGameMode(GameMode.CREATIVE);
        sync(server);
    }

    private static void say(MinecraftServer server, String s) {
        server.getPlayerManager().broadcast(Text.literal(s), false);
    }

    private static void sync(MinecraftServer server) {
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            var out = PacketByteBufs.create();
            out.writeInt(team(p));
            out.writeBoolean(active);
            out.writeInt(tickets[0]);
            out.writeInt(tickets[1]);
            ServerPlayNetworking.send(p, STATE, out);
        }
    }
}
