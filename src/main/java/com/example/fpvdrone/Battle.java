package com.example.fpvdrone;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import org.joml.Vector3f;

import java.util.*;

// Бой: стороны, режимы, раунды, магазин, бот-командир и приказы
public class Battle {
    public static final Identifier START = DroneMod.id("start"), STOP = DroneMod.id("stop"),
            SIDE = DroneMod.id("side"), ORDER = DroneMod.id("order"), STATE = DroneMod.id("state"),
            BUY = DroneMod.id("buy");
    // команды приказа
    public static final int MOVE = 0, HOLD = 1, FOLLOW = 2;
    // режимы
    public static final int TICKETS = 0, CAPTURE = 1, BOMB = 2, WAVES = 3;
    public static final String[] MODES = {"Бой на очки", "Захват точек", "Бомба", "Волны"};
    public static final String[] SHOP = {"Автомат", "Снайперка", "Гранаты x2", "FPV-шлем", "Дрон",
            "Дрон-бомбардир", "Противотанковый дрон", "Антидроновое ружьё", "Машина РЭБ", "Аптечка", "Боец", "ПТУР"};
    public static final int[] PRICES = {1500, 3000, 400, 500, 800, 2000, 2500, 1200, 2500, 600, 1000, 2500};

    private static final Map<UUID, Integer> TEAMS = new HashMap<>();
    private static final Map<UUID, Integer> MONEY = new HashMap<>();
    private static final int[] score = new int[2]; // жизни, очки или выигранные раунды
    private static boolean active, bot;
    private static ServerWorld world;
    private static int mode, cx, cz, ticks, host;
    private static UUID starter;
    // захват точек: владелец (-1 ничья) и прогресс от -100 (красные) до 100 (синие)
    private static final int[] owner = new int[3], progress = new int[3];
    // бомба
    private static int freeze, roundTime, fuse, planting, defusing;
    private static BlockPos bomb;
    // волны
    private static int wave, pause;

    public static int team(PlayerEntity p) { return TEAMS.getOrDefault(p.getUuid(), 1); }

    static void init() {
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
            active = false;
            world = null;
            TEAMS.clear();
            MONEY.clear();
        });
        ServerPlayNetworking.registerGlobalReceiver(SIDE, (server, player, handler, buf, sender) -> server.execute(() -> {
            if (active) return;
            TEAMS.put(player.getUuid(), 1 - team(player));
            sync(server);
        }));
        ServerPlayNetworking.registerGlobalReceiver(START, (server, player, handler, buf, sender) -> {
            boolean vsBot = buf.readBoolean();
            int x = buf.readInt(), z = buf.readInt(), m = buf.readInt();
            server.execute(() -> {
                if (!player.isCreative() || active || m < 0 || m >= MODES.length) return;
                start(server, player, vsBot || m == WAVES, x, z, m);
            });
        });
        ServerPlayNetworking.registerGlobalReceiver(STOP, (server, player, handler, buf, sender) -> server.execute(() -> {
            if (active && player.getUuid().equals(starter)) finish(server, "Бой остановлен");
        }));
        ServerPlayNetworking.registerGlobalReceiver(BUY, (server, player, handler, buf, sender) -> {
            int id = buf.readInt();
            server.execute(() -> buy(player, id));
        });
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
        // в режимах с раундами игрок не умирает по-настоящему
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (!active || !(entity instanceof ServerPlayerEntity p) || mode != BOMB && mode != WAVES) return true;
            p.setHealth(p.getMaxHealth());
            p.changeGameMode(GameMode.SPECTATOR);
            if (mode == WAVES && world.getPlayers().stream().allMatch(ServerPlayerEntity::isSpectator))
                finish(world.getServer(), "Отряд разбит. Пройдено волн: " + (wave - 1));
            return false;
        });
        ServerTickEvents.END_SERVER_TICK.register(Battle::tick);
    }

    private static void start(MinecraftServer server, ServerPlayerEntity player, boolean vsBot, int x, int z, int m) {
        active = true;
        bot = vsBot;
        mode = m;
        world = player.getServerWorld();
        starter = player.getUuid();
        cx = x;
        cz = z;
        ticks = 0;
        score[0] = score[1] = mode == TICKETS ? 40 : 0;
        Arrays.fill(owner, -1);
        Arrays.fill(progress, 0);
        wave = 0;
        pause = 300;
        server.setDifficulty(Difficulty.NORMAL, true);
        if (vsBot) TEAMS.put(player.getUuid(), 1);
        host = team(player);
        MONEY.clear();
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            MONEY.put(p.getUuid(), mode == WAVES ? 2000 : 800);
            toBase(p);
            Item[] kit = mode == BOMB || mode == WAVES
                    ? new Item[]{War.RIFLE, War.TABLET, DroneMod.HELMET}
                    : new Item[]{War.RIFLE, War.SNIPER, War.TABLET, DroneMod.HELMET,
                            DroneMod.DRONE, DroneMod.DRONE, DroneMod.DRONE};
            for (Item item : kit) p.getInventory().insertStack(new ItemStack(item));
            if (kit.length > 3) p.getInventory().insertStack(new ItemStack(War.GRENADE, 4));
        }
        if (mode == BOMB) newRound();
        if (mode == WAVES) {
            clear();
            for (int i = 0; i < 6; i++) soldier(host, i);
        }
        say(server, MODES[mode] + "! Магазин: клавиша B");
        sync(server);
    }

    private static void toBase(ServerPlayerEntity p) {
        BlockPos b = base(team(p), 0);
        p.changeGameMode(GameMode.SURVIVAL);
        p.setHealth(p.getMaxHealth());
        p.teleport(world, b.getX() + 0.5, b.getY(), b.getZ() + 0.5, team(p) == 0 ? 0 : 180, 0);
    }

    private static BlockPos ground(int x, int z) {
        world.getChunk(x >> 4, z >> 4);
        return new BlockPos(x, world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z), z);
    }

    private static BlockPos base(int side, int dx) { return ground(cx + dx, cz + (side == 0 ? -38 : 38)); }

    private static Box area() { return new Box(cx - 80, -64, cz - 80, cx + 80, 320, cz + 80); }

    private static List<SoldierEntity> soldiers(int side) {
        return new ArrayList<>(world.getEntitiesByClass(SoldierEntity.class, area(), e -> e.side() == side && e.isAlive()));
    }

    private static int alive(int side) {
        return soldiers(side).size() + (int) world.getPlayers().stream()
                .filter(p -> team(p) == side && p.isAlive() && !p.isSpectator()).count();
    }

    private static void clear() {
        world.getEntitiesByClass(SoldierEntity.class, area(), e -> true).forEach(Entity::discard);
    }

    private static SoldierEntity soldier(int side, int i) {
        SoldierEntity s = new SoldierEntity(War.SOLDIER, world);
        BlockPos p = base(side, (i % 8) * 2 - 7);
        s.refreshPositionAndAngles(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0, 0);
        s.setSide(side);
        s.setRole(world.random.nextInt(Defs.ROLES.length));
        world.spawnEntity(s);
        return s;
    }

    private static void send(List<SoldierEntity> squad, BlockPos goal, int limit) {
        squad.removeIf(SoldierEntity::hasOrder);
        Collections.shuffle(squad);
        for (int i = 0; i < Math.min(limit, squad.size()); i++) squad.get(i).command(MOVE, goal.add(i % 4 * 2 - 3, 0, i / 4));
    }

    private static void ring(BlockPos p, int color) {
        Vector3f c = new Vector3f((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f);
        for (int i = 0; i < 24; i++) {
            double a = i * Math.PI / 12;
            world.spawnParticles(new DustParticleEffect(c, 1.5f), p.getX() + 0.5 + Math.cos(a) * 4, p.getY() + 0.3,
                    p.getZ() + 0.5 + Math.sin(a) * 4, 1, 0, 0, 0, 0);
        }
    }

    private static boolean near(Entity e, BlockPos p, double r) {
        return Math.hypot(e.getX() - p.getX() - 0.5, e.getZ() - p.getZ() - 0.5) <= r && Math.abs(e.getY() - p.getY()) < 6;
    }

    private static int count(int side, BlockPos p, double r) {
        return (int) (soldiers(side).stream().filter(s -> near(s, p, r)).count() + world.getPlayers().stream()
                .filter(pl -> team(pl) == side && pl.isAlive() && !pl.isSpectator() && near(pl, p, r)).count());
    }

    private static void tick(MinecraftServer server) {
        if (!active) return;
        ticks++;
        switch (mode) {
            case TICKETS -> tickets();
            case CAPTURE -> capture(server);
            case BOMB -> bombTick(server);
            default -> waves(server);
        }
        if (active && ticks % 20 == 0) sync(server);
    }

    private static void reinforce() {
        if (ticks % 600 == 0) for (int side = 0; side < 2; side++)
            for (int i = 0, n = soldiers(side).size(); i < Math.min(4, 16 - n); i++) soldier(side, i);
    }

    private static void tickets() {
        reinforce();
        if (!bot || ticks % 300 != 100) return;
        List<Entity> targets = new ArrayList<>(soldiers(host));
        world.getPlayers().stream().filter(p -> team(p) == host && p.isAlive()).forEach(targets::add);
        if (!targets.isEmpty()) send(soldiers(1 - host), targets.get(world.random.nextInt(targets.size())).getBlockPos(), 5);
    }

    private static BlockPos point(int i) { return ground(cx + (i - 1) * 22, cz); }

    private static void capture(MinecraftServer server) {
        reinforce();
        if (ticks % 10 == 0) for (int i = 0; i < 3; i++) {
            BlockPos p = point(i);
            int diff = count(1, p, 4.5) - count(0, p, 4.5);
            progress[i] = Math.max(-100, Math.min(100, progress[i] + Integer.signum(diff) * 8));
            if (Math.abs(progress[i]) == 100) owner[i] = progress[i] > 0 ? 1 : 0;
            ring(p, owner[i] < 0 ? 0xFFFFFF : owner[i] == 0 ? 0xFF2020 : 0x2060FF);
        }
        if (ticks % 40 == 0) {
            for (int o : owner) if (o >= 0) score[o]++;
            for (int side = 0; side < 2; side++) if (score[side] >= 150) {
                finish(server, side == 0 ? "ПОБЕДА КРАСНЫХ!" : "ПОБЕДА СИНИХ!");
                return;
            }
        }
        if (bot && ticks % 200 == 50) {
            int enemy = 1 - host;
            for (int i = 0; i < 3; i++) if (owner[i] != enemy) send(soldiers(enemy), point(i), 4);
        }
    }

    private static BlockPos site(int i) {
        return ground(cx + (i == 0 ? -20 : 20), cz + (host == 0 ? 18 : -18));
    }

    private static void newRound() {
        clear();
        bomb = null;
        freeze = 300;
        roundTime = 2400;
        planting = defusing = 0;
        for (ServerPlayerEntity p : world.getPlayers()) toBase(p);
        for (int side = 0; side < 2; side++) for (int i = 0; i < 8; i++) soldier(side, i).setAiDisabled(true);
    }

    private static void roundEnd(MinecraftServer server, int winner, String why) {
        score[winner]++;
        say(server, why + " Раунд за " + (winner == 0 ? "красными. " : "синими. ") + score[0] + " : " + score[1]);
        for (ServerPlayerEntity p : world.getPlayers()) MONEY.merge(p.getUuid(), team(p) == winner ? 2000 : 1200, Integer::sum);
        if (score[winner] >= 4) finish(server, winner == 0 ? "ПОБЕДА КРАСНЫХ!" : "ПОБЕДА СИНИХ!");
        else newRound();
    }

    private static void bombTick(MinecraftServer server) {
        int att = host, def = 1 - host;
        if (freeze > 0) {
            if (--freeze == 0) {
                world.getEntitiesByClass(SoldierEntity.class, area(), e -> true).forEach(s -> s.setAiDisabled(false));
                say(server, "Раунд начался! Заложите бомбу: стойте на точке, сидя (Shift)");
                if (bot) for (int i = 0; i < 2; i++) send(soldiers(def), site(i), 4);
            }
            return;
        }
        if (ticks % 10 == 0) for (int i = 0; i < 2; i++) ring(site(i), 0xFFC000);
        if (bomb == null) {
            if (alive(att) == 0) { roundEnd(server, def, "Атакующие уничтожены."); return; }
            if (alive(def) == 0) { roundEnd(server, att, "Защитники уничтожены."); return; }
            if (--roundTime <= 0) { roundEnd(server, def, "Время вышло."); return; }
            BlockPos at = null;
            boolean byPlayer = false;
            for (int i = 0; i < 2; i++) {
                BlockPos s = site(i);
                for (ServerPlayerEntity p : world.getPlayers())
                    if (team(p) == att && p.isAlive() && !p.isSpectator() && p.isSneaking() && near(p, s, 4)) {
                        at = p.getBlockPos();
                        byPlayer = true;
                    }
                if (at == null && soldiers(att).stream().anyMatch(e -> near(e, s, 4))) at = s;
            }
            planting = at == null ? 0 : planting + 1;
            if (at != null && planting >= (byPlayer ? 60 : 120)) {
                bomb = at;
                fuse = 900;
                say(server, "БОМБА ЗАЛОЖЕНА! 45 секунд");
                if (bot) send(soldiers(def), bomb, 8);
            }
            return;
        }
        if (--fuse <= 0) {
            world.createExplosion(null, bomb.getX(), bomb.getY(), bomb.getZ(), 6, false, World.ExplosionSourceType.NONE);
            roundEnd(server, att, "Бомба взорвалась.");
            return;
        }
        if (ticks % Math.max(5, fuse / 45) == 0)
            world.playSound(null, bomb, SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), SoundCategory.BLOCKS, 3, 2);
        world.spawnParticles(ParticleTypes.FLAME, bomb.getX() + 0.5, bomb.getY() + 0.3, bomb.getZ() + 0.5, 2, 0.1, 0.1, 0.1, 0);
        if (alive(def) == 0) { roundEnd(server, att, "Защитники уничтожены."); return; }
        boolean player = world.getPlayers().stream().anyMatch(p -> team(p) == def && p.isAlive() && !p.isSpectator()
                && p.isSneaking() && near(p, bomb, 2.5));
        boolean soldier = soldiers(def).stream().anyMatch(e -> near(e, bomb, 3));
        defusing = player || soldier ? defusing + 1 : 0;
        if (defusing >= (player ? 100 : 160)) roundEnd(server, def, "Бомба обезврежена.");
    }

    private static void waves(MinecraftServer server) {
        int enemy = 1 - host;
        if (pause > 0) {
            if (--pause > 0) return;
            wave++;
            for (int i = 0; i < Math.min(30, 4 + wave * 2); i++) soldier(enemy, i);
            say(server, "Волна " + wave + "!");
            return;
        }
        if (ticks % 20 == 0 && soldiers(enemy).isEmpty()) {
            pause = 400;
            say(server, "Волна отбита! 20 секунд на покупки (B)");
            for (ServerPlayerEntity p : world.getPlayers()) {
                MONEY.merge(p.getUuid(), 500 + wave * 100, Integer::sum);
                if (p.isSpectator()) toBase(p);
            }
            for (int i = 0, n = soldiers(host).size(); i < Math.min(2, 8 - n); i++) soldier(host, i);
            return;
        }
        if (ticks % 200 == 0) world.getPlayers().stream().filter(p -> !p.isSpectator()).findFirst()
                .ifPresent(p -> send(soldiers(enemy), p.getBlockPos(), 30));
    }

    private static boolean canBuy(ServerPlayerEntity p) {
        return active && p.isAlive() && !p.isSpectator()
                && (mode == TICKETS || mode == CAPTURE || mode == BOMB && freeze > 0 || mode == WAVES && pause > 0);
    }

    private static void buy(ServerPlayerEntity p, int id) {
        if (id < 0 || id >= SHOP.length || !canBuy(p)) return;
        int money = MONEY.getOrDefault(p.getUuid(), 0);
        if (money < PRICES[id]) {
            p.sendMessage(Text.literal("Не хватает денег"), true);
            return;
        }
        MONEY.put(p.getUuid(), money - PRICES[id]);
        ItemStack stack = switch (id) {
            case 0 -> new ItemStack(War.RIFLE);
            case 1 -> new ItemStack(War.SNIPER);
            case 2 -> new ItemStack(War.GRENADE, 2);
            case 3 -> new ItemStack(DroneMod.HELMET);
            case 4 -> new ItemStack(DroneMod.DRONE);
            case 5 -> new ItemStack(DroneMod.BOMBER);
            case 6 -> new ItemStack(DroneMod.ANTITANK);
            case 7 -> new ItemStack(War.JAMMER);
            case 9 -> new ItemStack(Items.GOLDEN_APPLE);
            case 11 -> new ItemStack(War.ATGM);
            default -> ItemStack.EMPTY;
        };
        if (!stack.isEmpty()) p.getInventory().offerOrDrop(stack);
        if (id == 8) {
            TargetEntity ew = new TargetEntity(War.TARGET, p.getServerWorld());
            ew.setup(9, team(p));
            var back = p.getRotationVector().multiply(1, 0, 1).normalize().multiply(-3);
            ew.refreshPositionAndAngles(p.getX() + back.x, p.getY(), p.getZ() + back.z, p.getYaw(), 0);
            p.getServerWorld().spawnEntity(ew);
        }
        if (id == 10) {
            SoldierEntity s = soldier(team(p), 0);
            s.refreshPositionAndAngles(p.getX(), p.getY(), p.getZ(), p.getYaw(), 0);
            s.command(FOLLOW, null);
        }
        sync(p.getServer());
    }

    // деньги за убийство
    static void reward(Entity killer, Entity victim) {
        if (!active || !(killer instanceof ServerPlayerEntity p)) return;
        if (victim instanceof SoldierEntity s && s.side() == team(p)) return;
        MONEY.merge(p.getUuid(), 300, Integer::sum);
    }

    // вызывается из ленты убийств
    static void death(Entity victim) {
        if (!active || mode != TICKETS) return;
        int side = victim instanceof SoldierEntity s ? s.side() : victim instanceof PlayerEntity p ? team(p) : -1;
        if (side < 0) return;
        score[side]--;
        MinecraftServer server = world.getServer();
        if (score[side] <= 0) finish(server, side == 0 ? "ПОБЕДА СИНИХ!" : "ПОБЕДА КРАСНЫХ!");
        else sync(server);
    }

    private static void finish(MinecraftServer server, String message) {
        active = false;
        say(server, message);
        world.getEntitiesByClass(SoldierEntity.class, area(), e -> true).forEach(s -> s.setAiDisabled(false));
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList())
            if (p.getUuid().equals(starter) || p.isSpectator()) p.changeGameMode(GameMode.CREATIVE);
        sync(server);
    }

    private static void say(MinecraftServer server, String s) {
        server.getPlayerManager().broadcast(Text.literal(s), false);
    }

    private static String info() {
        if (mode == CAPTURE) {
            StringBuilder s = new StringBuilder("Точки:");
            for (int i = 0; i < 3; i++) s.append(' ').append("ABC".charAt(i)).append('=')
                    .append(owner[i] < 0 ? "-" : owner[i] == 0 ? "кр" : "син");
            return s.toString();
        }
        if (mode == BOMB) return freeze > 0 ? "Закупка: " + freeze / 20 + " с"
                : bomb != null ? "БОМБА: " + fuse / 20 + " с" : "До конца раунда: " + roundTime / 20 + " с";
        if (mode == WAVES) return pause > 0 ? "Следующая волна: " + pause / 20 + " с" : "Волна " + wave;
        return "";
    }

    private static void sync(MinecraftServer server) {
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            var out = PacketByteBufs.create();
            out.writeInt(team(p));
            out.writeBoolean(active);
            out.writeInt(score[0]);
            out.writeInt(score[1]);
            out.writeString(info());
            out.writeInt(MONEY.getOrDefault(p.getUuid(), 0));
            out.writeBoolean(canBuy(p));
            ServerPlayNetworking.send(p, STATE, out);
        }
    }
}
