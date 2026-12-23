package com.example.fpvdrone.client;

import com.example.fpvdrone.DroneEntity;
import com.example.fpvdrone.DroneMod;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;

import java.util.*;

// Наклон камеры, трюки и гоночный таймер
public class DroneTricks {
    public static boolean acro;
    private static float roll, prevRoll, prevYaw;
    private static int rollTicks, flipTicks;
    private static BlockPos start, lastGate;
    private static final Set<BlockPos> passed = new HashSet<>();
    private static final Map<BlockPos, Long> best = new HashMap<>();
    private static long t0, lastLap;

    static void reset() {
        acro = false;
        roll = prevRoll = 0;
        rollTicks = flipTicks = 0;
        start = lastGate = null;
        lastLap = 0;
        prevYaw = DroneClient.drone.getYaw();
        passed.clear();
    }

    static void tick(MinecraftClient client, DroneEntity d, KeyBinding a, KeyBinding r, KeyBinding f) {
        while (a.wasPressed()) acro = !acro;
        while (r.wasPressed()) if (acro && rollTicks == 0) rollTicks = 12;
        while (f.wasPressed()) if (acro && flipTicks == 0) flipTicks = 12;
        if (rollTicks > 0) rollTicks--;
        if (flipTicks > 0) flipTicks--;

        float side = (client.options.rightKey.isPressed() ? 1 : 0) - (client.options.leftKey.isPressed() ? 1 : 0);
        float turn = MathHelper.wrapDegrees(d.getYaw() - prevYaw);
        prevYaw = d.getYaw();
        float target = MathHelper.clamp(side * 15 + turn * 2, -35, 35) * (acro ? 1.5f : 1);
        prevRoll = roll;
        roll += (target - roll) * 0.2f;

        BlockPos gate = null;
        for (BlockPos p : BlockPos.iterateOutwards(d.getBlockPos(), 1, 1, 1)) {
            if (client.world.getBlockState(p).isOf(DroneMod.GATE)) {
                gate = p.toImmutable();
                break;
            }
        }
        if (gate == null || gate.equals(lastGate)) return;
        lastGate = gate;
        long now = System.currentTimeMillis();
        if (start == null) {
            start = gate;
            t0 = now;
        } else if (gate.equals(start)) {
            if (passed.isEmpty()) return;
            lastLap = now - t0;
            best.merge(start, lastLap, Math::min);
            passed.clear();
            t0 = now;
        } else {
            passed.add(gate);
        }
    }

    public static float roll(float delta) {
        float spin = rollTicks > 0 ? (12 - rollTicks + delta) * 30 : 0;
        return MathHelper.lerp(delta, prevRoll, roll) + spin;
    }

    public static float flip(float delta) {
        return flipTicks > 0 ? (12 - flipTicks + delta) * 30 : 0;
    }

    static String race() {
        if (start == null) return "";
        Long b = best.get(start);
        return String.format(Locale.ROOT, "LAP %.1f  LAST %.1f  BEST %.1f",
                (System.currentTimeMillis() - t0) / 1000.0, lastLap / 1000.0, b == null ? 0 : b / 1000.0);
    }
}
