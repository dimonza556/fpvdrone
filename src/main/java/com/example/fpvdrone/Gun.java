package com.example.fpvdrone;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Общее для стрелкового оружия: бег игрока (для разброса) и полёт пули
public class Gun {
    private static final Map<UUID, Vec3d> LAST = new HashMap<>();
    private static final Map<UUID, Double> SPEED = new HashMap<>();

    static void init() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (var p : server.getPlayerManager().getPlayerList()) {
                Vec3d now = p.getPos(), old = LAST.put(p.getUuid(), now);
                SPEED.put(p.getUuid(), old == null ? 0 : Math.hypot(now.x - old.x, now.z - old.z));
            }
        });
    }

    // 0 стоит, 1 бежит
    static float movement(PlayerEntity p) {
        return (float) Math.min(1, SPEED.getOrDefault(p.getUuid(), 0.0) / 0.2);
    }

    // kick: уход вверх, spread: случайный разброс (всё в градусах)
    static void fire(ServerWorld world, PlayerEntity user, float kick, float spread, double range, float damage) {
        double angle = world.random.nextDouble() * Math.PI * 2;
        double radius = Math.sqrt(world.random.nextDouble()) * spread;
        Vec3d from = user.getEyePos();
        Vec3d dir = Vec3d.fromPolar((float) (user.getPitch() - kick + Math.sin(angle) * radius),
                (float) (user.getYaw() + Math.cos(angle) * radius));
        Vec3d to = world.raycast(new RaycastContext(from, from.add(dir.multiply(range)),
                RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, user)).getPos();
        var hit = ProjectileUtil.raycast(user, from, to, new Box(from, to).expand(1),
                e -> !e.isSpectator() && e.canHit() && e != user.getVehicle(), from.squaredDistanceTo(to));
        if (hit != null) {
            Entity e = hit.getEntity();
            to = hit.getPos();
            boolean head = false;
            if (e instanceof LivingEntity l) {
                l.timeUntilRegen = 0;
                head = to.y > l.getEyeY() - 0.3; // в голову урон больше
                if (head) damage *= 2.5f;
            }
            if (e.damage(world.getDamageSources().playerAttack(user), damage))
                Combat.marker(user, head, !e.isAlive());
        }
        Vec3d muzzle = from.add(user.getRotationVec(1).multiply(1.2)).add(0, -0.2, 0); // вспышка из ствола
        world.spawnParticles(ParticleTypes.SMALL_FLAME, muzzle.x, muzzle.y, muzzle.z, 4, 0.04, 0.04, 0.04, 0.01);
        world.spawnParticles(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, 3, 0.05, 0.05, 0.05, 0.01);
        for (int i = 1; i < 12; i++) {
            Vec3d p = from.lerp(to, i / 12.0);
            world.spawnParticles(ParticleTypes.CRIT, p.x, p.y - 0.15, p.z, 1, 0, 0, 0, 0);
        }
    }
}
