package com.example.fpvdrone;

import net.minecraft.entity.*;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.EntitySpawnS2CPacket;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.UUID;

public class DroneEntity extends Entity {
    private static final double SPEED = 0.5; // блоков за тик

    private UUID owner;
    private float forward, strafe, up;
    private int idle;
    // только клиент
    public boolean piloted;
    private double tx, ty, tz;
    private int steps;

    public DroneEntity(EntityType<?> type, World world) {
        super(type, world);
        setNoGravity(true);
    }

    public void setOwner(UUID id) { owner = id; }
    public boolean isOwner(PlayerEntity p) { return p.getUuid().equals(owner); }

    public void control(float f, float s, float u, float yaw, float pitch) {
        forward = MathHelper.clamp(f, -1, 1);
        strafe = MathHelper.clamp(s, -1, 1);
        up = MathHelper.clamp(u, -1, 1);
        setRotation(yaw, pitch);
        idle = 0;
    }

    @Override
    public void tick() {
        super.tick();
        if (getWorld().isClient) {
            if (steps > 0) {
                setPosition(getX() + (tx - getX()) / steps,
                        getY() + (ty - getY()) / steps,
                        getZ() + (tz - getZ()) / steps);
                steps--;
            }
            return;
        }
        if (++idle > 5) forward = strafe = up = 0; // нет сигнала: зависаем

        float rad = getYaw() * MathHelper.RADIANS_PER_DEGREE;
        double sin = MathHelper.sin(rad), cos = MathHelper.cos(rad);
        Vec3d target = new Vec3d(strafe * cos - forward * sin, up, forward * cos + strafe * sin);
        if (target.lengthSquared() > 1) target = target.normalize();
        Vec3d v = getVelocity().lerp(target.multiply(SPEED), 0.25); // инерция

        PlayerEntity p = owner == null ? null : getWorld().getPlayerByUuid(owner);
        if (p != null) {
            double next = getPos().add(v).distanceTo(p.getPos());
            if (next > DroneMod.RANGE && next > distanceTo(p)) v = Vec3d.ZERO;
        }
        setVelocity(v);
        move(MovementType.SELF, v);
    }

    @Override
    public void updateTrackedPositionAndAngles(double x, double y, double z, float yaw, float pitch,
                                               int interpolationSteps, boolean interpolate) {
        tx = x; ty = y; tz = z;
        steps = 2;
        if (!piloted) setRotation(yaw, pitch);
    }

    @Override
    public boolean canHit() { return !isRemoved(); }

    // Удар владельца: дрон возвращается предметом
    @Override
    public boolean damage(DamageSource source, float amount) {
        if (!getWorld().isClient && !isRemoved()
                && source.getAttacker() instanceof PlayerEntity p && isOwner(p)) {
            dropItem(DroneMod.DRONE);
            discard();
            return true;
        }
        return false;
    }

    @Override
    protected float getEyeHeight(EntityPose pose, EntityDimensions dimensions) { return 0.2f; }

    @Override
    protected void initDataTracker() {}

    @Override
    protected void readCustomDataFromNbt(NbtCompound nbt) {
        if (nbt.containsUuid("Owner")) owner = nbt.getUuid("Owner");
    }

    @Override
    protected void writeCustomDataToNbt(NbtCompound nbt) {
        if (owner != null) nbt.putUuid("Owner", owner);
    }

    @Override
    public Packet<ClientPlayPacketListener> createSpawnPacket() { return new EntitySpawnS2CPacket(this); }
}
