package com.example.fpvdrone;

import net.minecraft.entity.*;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.*;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.EntitySpawnS2CPacket;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;

// Техника, цели, боеприпасы и разведчик
public class TargetEntity extends Entity {
    private static final TrackedData<Integer> KIND =
            DataTracker.registerData(TargetEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Float> AIM =
            DataTracker.registerData(TargetEntity.class, TrackedDataHandlerRegistry.FLOAT);
    private int side;
    private float taken;
    private boolean dead;
    private double cx, cy, cz; // центр круга разведчика
    private boolean hasCenter;

    public TargetEntity(EntityType<?> type, World world) { super(type, world); }

    public void setup(int kind, int team) {
        dataTracker.set(KIND, MathHelper.clamp(kind, 0, Defs.OBJECTS.length - 1));
        side = team;
        calculateDimensions();
    }

    public int kind() { return dataTracker.get(KIND); }
    public int side() { return side; }
    public float aim() { return dataTracker.get(AIM); }
    public Defs.Obj def() { return Defs.OBJECTS[kind()]; }

    @Override
    public EntityDimensions getDimensions(EntityPose pose) {
        return EntityDimensions.changing(def().width() * Defs.scale(kind()), def().height() * Defs.scale(kind()));
    }

    @Override
    public void onTrackedDataSet(TrackedData<?> data) {
        super.onTrackedDataSet(data);
        if (KIND.equals(data)) calculateDimensions();
    }

    @Override
    public void tick() {
        super.tick();
        if (getWorld().isClient) return;
        if (kind() == Defs.RECON) {
            if (!hasCenter) {
                cx = getX();
                cy = getY();
                cz = getZ();
                hasCenter = true;
            }
            double a = age * 0.03;
            double y = Math.min(cy + 40, getY() + 0.3);
            setYaw((float) (-a * MathHelper.DEGREES_PER_RADIAN));
            setPosition(cx + Math.cos(a) * 10 * Math.min(1, age / 100.0), y, cz + Math.sin(a) * 10 * Math.min(1, age / 100.0));
        } else if (def().gun() && age % 12 == 0) {
            shoot();
        }
    }

    private void shoot() {
        var enemies = getWorld().getEntitiesByClass(LivingEntity.class, getBoundingBox().expand(24),
                e -> e.isAlive() && (e instanceof HostileEntity || e instanceof SoldierEntity s && s.side() != side
                        || e instanceof PlayerEntity p && Battle.team(p) != side && !p.isCreative() && !p.isSpectator())
                        && e.canSee(this));
        enemies.stream().min(java.util.Comparator.comparingDouble(this::squaredDistanceTo)).ifPresent(e -> {
            dataTracker.set(AIM, (float) Math.toDegrees(Math.atan2(-(e.getX() - getX()), e.getZ() - getZ())));
            playSound(SoundEvents.ENTITY_FIREWORK_ROCKET_BLAST, 2f, 0.8f);
            e.damage(getDamageSources().generic(), 4);
            if (!e.isAlive() && getWorld() instanceof net.minecraft.server.world.ServerWorld sw)
                KillFeed.send(sw, this, null, e);
        });
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (getWorld().isClient || dead || isRemoved()) return false;
        // убрать без взрыва: Shift + удар в творческом режиме
        if (source.getAttacker() instanceof PlayerEntity p && p.isCreative() && p.isSneaking()) {
            discard();
            return true;
        }
        // технику (первые 10 видов) не берут пули, кулаки и гранаты
        if (kind() <= 9 && (source.getSource() instanceof PlayerEntity
                || source.getSource() instanceof GrenadeEntity)) return false;
        taken += amount;
        if (taken >= def().hp()) {
            dead = true;
            Entity attacker = source.getAttacker();
            if (attacker != null && getWorld() instanceof net.minecraft.server.world.ServerWorld sw)
                KillFeed.send(sw, attacker, source, this);
            getWorld().createExplosion(this, getDamageSources().explosion(this, attacker), null,
                    getX(), getY() + 0.5, getZ(), def().power(), def().fire(), World.ExplosionSourceType.TNT);
            discard();
        }
        return true;
    }

    @Override
    public boolean canHit() { return !isRemoved(); }

    @Override
    protected void initDataTracker() {
        dataTracker.startTracking(KIND, 0);
        dataTracker.startTracking(AIM, 0f);
    }

    @Override
    protected void readCustomDataFromNbt(NbtCompound n) {
        setup(n.getInt("Kind"), n.getInt("Side"));
        taken = n.getFloat("Taken");
        hasCenter = n.contains("CX");
        cx = n.getDouble("CX");
        cy = n.getDouble("CY");
        cz = n.getDouble("CZ");
    }

    @Override
    protected void writeCustomDataToNbt(NbtCompound n) {
        n.putInt("Kind", kind());
        n.putInt("Side", side);
        n.putFloat("Taken", taken);
        if (hasCenter) {
            n.putDouble("CX", cx);
            n.putDouble("CY", cy);
            n.putDouble("CZ", cz);
        }
    }

    @Override
    public Packet<ClientPlayPacketListener> createSpawnPacket() { return new EntitySpawnS2CPacket(this); }
}
