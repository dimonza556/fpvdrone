package com.example.fpvdrone;

import net.minecraft.entity.*;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.ai.NoPenaltyTargeting;
import net.minecraft.entity.mob.AbstractSkeletonEntity;
import net.minecraft.entity.mob.IllagerEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.mob.WitchEntity;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.entity.passive.MerchantEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.EntitySpawnS2CPacket;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import net.minecraft.entity.data.*;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.ItemScatterer;

import java.util.UUID;

public class DroneEntity extends Entity {
    private static final double ACCEL = 0.04;      // тяга: максимум около 1 блока за тик

    // 0 обычный, 1 гоночный, 2 грузовой, 3 разведчик, 4 противотанковый, 5 бомбардир
    private static final TrackedData<Integer> KIND =
            DataTracker.registerData(DroneEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private final SimpleInventory cargo = new SimpleInventory(27);
    public boolean acro;

    public int kind() { return dataTracker.get(KIND); }
    public void setKind(int k) { dataTracker.set(KIND, k); }
    public double range() { return (kind() == 3 ? 120 : DroneMod.RANGE) + (linked() ? 45 : 0); }

    // рядом разведчик = хорошая связь
    public boolean linked() {
        return !getWorld().getEntitiesByClass(TargetEntity.class, getBoundingBox().expand(48, 80, 48),
                t -> t.kind() == Defs.RECON).isEmpty();
    }
    private double accel() { return new double[]{ACCEL, 0.055, 0.025, ACCEL, 0.012, 0.03}[kind()]; }

    @Override
    public EntityDimensions getDimensions(EntityPose pose) {
        return kind() == 4 ? EntityDimensions.fixed(1.4f, 0.7f) : super.getDimensions(pose);
    }

    @Override
    public void onTrackedDataSet(TrackedData<?> data) {
        super.onTrackedDataSet(data);
        if (KIND.equals(data)) calculateDimensions();
    }

    private UUID owner;
    private int jammed, bombs = 6, nextBomb;

    public void jam(int time) { jammed = time; }

    // бомбардир сбрасывает гранаты вниз
    public void drop(PlayerEntity pilot) {
        if (age < nextBomb || jammed > 0) return;
        if (bombs <= 0) {
            pilot.sendMessage(Text.literal("Гранаты кончились"), true);
            return;
        }
        nextBomb = age + 20;
        bombs--;
        GrenadeEntity g = new GrenadeEntity(pilot, getWorld());
        g.setPosition(getX(), getY() - 0.4, getZ());
        g.setVelocity(getVelocity().x, -0.2, getVelocity().z);
        getWorld().spawnEntity(g);
        pilot.sendMessage(Text.literal("Гранаты: " + bombs + " / 6"), true);
    }

    // вражеская машина РЭБ рядом глушит управление
    private boolean nearEw(PlayerEntity p) {
        return !getWorld().getEntitiesByClass(TargetEntity.class, getBoundingBox().expand(24),
                t -> t.kind() == 9 && t.side() != Battle.team(p)).isEmpty();
    }
    private float forward, strafe, up;
    private int idle = 100;
    public boolean isFlying() { return idle <= 5; }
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
        boolean flying = ++idle <= 5;
        if (!flying) forward = strafe = up = 0;
        if (flying && age % 5 == 0) scare();
        PlayerEntity pilot = owner == null ? null : getWorld().getPlayerByUuid(owner);
        if (age % 5 == 0 && pilot != null && nearEw(pilot)) jammed = Math.max(jammed, 10);
        if (jammed > 0) {
            jammed--;
            forward = strafe = up = 0;
            if (pilot != null) pilot.sendMessage(Text.literal("СИГНАЛ ПОДАВЛЕН"), true);
        }

        // Инерция: тяга только добавляется к скорости, поворот не меняет направление полёта
        float rad = getYaw() * MathHelper.RADIANS_PER_DEGREE;
        double sin = MathHelper.sin(rad), cos = MathHelper.cos(rad);
        // в акро тяга идёт туда, куда смотрит камера, и действует гравитация
        float tilt = acro && flying ? getPitch() * MathHelper.RADIANS_PER_DEGREE : 0;
        double flat = forward * MathHelper.cos(tilt);
        Vec3d thrust = new Vec3d(strafe * cos - flat * sin, up - forward * MathHelper.sin(tilt),
                flat * cos + strafe * sin);
        if (thrust.lengthSquared() > 1) thrust = thrust.normalize();
        Vec3d v = getVelocity().multiply(flying ? 0.96 : 0.8).add(thrust.multiply(accel()));
        if (acro && flying) v = v.add(0, -0.015, 0);
        if (jammed > 0) v = v.add(0, -0.03, 0);

        PlayerEntity p = owner == null ? null : getWorld().getPlayerByUuid(owner);
        if (p != null) {
            double next = getPos().add(v).distanceTo(p.getPos());
            if (next > range() && next > distanceTo(p)) v = Vec3d.ZERO;
        }

        // Моб на пути: взрыв
        if (flying && !getWorld().getOtherEntities(this, getBoundingBox().stretch(v).expand(0.25),
                e -> (e instanceof MobEntity || e instanceof TargetEntity) && e.isAlive()).isEmpty()) {
            explode();
            return;
        }

        Vec3d before = getPos();
        move(MovementType.SELF, v);
        Vec3d moved = getPos().subtract(before);
        // сколько скорости "съело" препятствие = сила удара
        // уцелеет только мягкая посадка: сверху вниз и почти без бокового хода
        boolean softLanding = !horizontalCollision && v.y <= 0 && v.y > -0.12
                && v.horizontalLength() < 0.1;
        if (flying && (horizontalCollision || verticalCollision) && !softLanding) {
            explode();
            return;
        }
        setVelocity(moved); // мягкое касание: просто гасим скорость в сторону блока
    }

    // умные мобы убегают от летящего дрона, если видят его
    private void scare() {
        for (PathAwareEntity mob : getWorld().getEntitiesByClass(PathAwareEntity.class,
                getBoundingBox().expand(16), m -> isSmart(m) && m.canSee(this))) {
            Vec3d away = NoPenaltyTargeting.findFrom(mob, 16, 7, getPos());
            if (away != null) mob.getNavigation().startMovingTo(away.x, away.y, away.z,
                    mob instanceof MerchantEntity ? 0.8 : 1.3);
        }
    }

    private static boolean isSmart(PathAwareEntity m) {
        return m instanceof MerchantEntity || m instanceof IronGolemEntity || m instanceof IllagerEntity
                || m instanceof WitchEntity || m instanceof AbstractSkeletonEntity;
    }

    public void detonate() { if (!isRemoved()) explode(); }

    private void explode() {
        PlayerEntity pilot = owner == null ? null : getWorld().getPlayerByUuid(owner);
        // сначала убираем дрон: иначе взрыв подбитой техники вернул бы его предметом
        discard();
        // противотанковый уничтожает любую технику рядом с первого удара
        if (kind() == 4) for (TargetEntity t : getWorld().getEntitiesByClass(TargetEntity.class,
                getBoundingBox().expand(2), Entity::isAlive))
            t.damage(getDamageSources().explosion(this, pilot), 10000);
        getWorld().createExplosion(this, getDamageSources().explosion(this, pilot), null,
                getX(), getY(), getZ(), kind() == 4 ? 4.5f : 3.0f, false, World.ExplosionSourceType.TNT);
        ItemScatterer.spawn(getWorld(), this, cargo);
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
            dropItem(DroneMod.drone(kind()));
            ItemScatterer.spawn(getWorld(), this, cargo);
            discard();
            return true;
        }
        return false;
    }

    @Override
    protected float getEyeHeight(EntityPose pose, EntityDimensions dimensions) { return 0.2f; }

    @Override
    protected void initDataTracker() { dataTracker.startTracking(KIND, 0); }

    // правый клик по грузовому дрону открывает сундук
    @Override
    public ActionResult interact(PlayerEntity player, Hand hand) {
        if (kind() != 2 || !isOwner(player)) return ActionResult.PASS;
        if (!getWorld().isClient) player.openHandledScreen(new SimpleNamedScreenHandlerFactory(
                (id, inv, p) -> GenericContainerScreenHandler.createGeneric9x3(id, inv, cargo),
                Text.translatable("entity.fpvdrone.drone")));
        return ActionResult.success(getWorld().isClient);
    }

    @Override
    protected void readCustomDataFromNbt(NbtCompound nbt) {
        if (nbt.containsUuid("Owner")) owner = nbt.getUuid("Owner");
        setKind(MathHelper.clamp(nbt.getInt("Kind"), 0, 5));
        cargo.readNbtList(nbt.getList("Cargo", 10));
    }

    @Override
    protected void writeCustomDataToNbt(NbtCompound nbt) {
        if (owner != null) nbt.putUuid("Owner", owner);
        nbt.putInt("Kind", kind());
        nbt.put("Cargo", cargo.toNbtList());
    }

    @Override
    public Packet<ClientPlayPacketListener> createSpawnPacket() { return new EntitySpawnS2CPacket(this); }
}
