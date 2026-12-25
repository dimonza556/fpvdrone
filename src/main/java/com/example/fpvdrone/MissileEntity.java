package com.example.fpvdrone;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.thrown.ThrownItemEntity;
import net.minecraft.item.Item;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

// Ракеты и снаряды
public class MissileEntity extends ThrownItemEntity {
    public static final int ATGM = 0, ROCKET = 1, SHELL = 2, BIG = 3, AUTO = 4;
    private static final float[] DAMAGE = {10000, 25, 32, 50, 4}, POWER = {3, 2.5f, 2.5f, 4, 0.8f},
            SPEED = {1.1f, 1.8f, 3f, 2.5f, 3f};
    private int kind;

    public MissileEntity(EntityType<? extends ThrownItemEntity> type, World world) { super(type, world); }

    public MissileEntity(LivingEntity owner, World world, int kind) {
        super(War.MISSILE_ENTITY, owner, world);
        this.kind = kind;
    }

    // запуск по взгляду стрелка
    public static void launch(PlayerEntity user, int kind, float spread) {
        MissileEntity m = new MissileEntity(user, user.getWorld(), kind);
        Vec3d p = user.getEyePos().add(user.getRotationVec(1).multiply(1.5));
        m.setPosition(p.x, p.y - 0.2, p.z);
        m.setVelocity(user, user.getPitch(), user.getYaw(), 0, SPEED[kind], spread);
        user.getWorld().spawnEntity(m);
        m.playSound(Combat.SNIPER_SHOT, 2f, kind == AUTO ? 1.4f : 0.6f);
    }

    @Override
    protected Item getDefaultItem() { return War.ATGM; }

    @Override
    protected float getGravity() { return kind == SHELL || kind == BIG ? 0.01f : 0; }

    @Override
    protected boolean canHit(Entity e) {
        Entity owner = getOwner();
        return super.canHit(e) && (owner == null || e != owner && !owner.isConnectedThroughVehicle(e));
    }

    @Override
    public void tick() {
        super.tick();
        if (!(getWorld() instanceof ServerWorld world) || isRemoved()) return;
        world.spawnParticles(ParticleTypes.SMOKE, getX(), getY(), getZ(), 2, 0.05, 0.05, 0.05, 0);
        // ПТУР летит туда, куда смотрит оператор
        if (kind == ATGM && getOwner() instanceof PlayerEntity p && p.isAlive()) {
            Vec3d eye = p.getEyePos();
            Vec3d aim = world.raycast(new RaycastContext(eye, eye.add(p.getRotationVec(1).multiply(160)),
                    RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, p)).getPos();
            var box = net.minecraft.entity.projectile.ProjectileUtil.raycast(p, eye, aim,
                    new net.minecraft.util.math.Box(eye, aim).expand(1), e -> e instanceof TargetEntity,
                    eye.squaredDistanceTo(aim));
            if (box != null) aim = box.getEntity().getBoundingBox().getCenter();
            setVelocity(getVelocity().lerp(aim.subtract(getPos()).normalize().multiply(SPEED[ATGM]), 0.3));
            velocityDirty = true;
        }
        if (age > 200) explode();
    }

    @Override
    protected void onCollision(HitResult hit) {
        super.onCollision(hit);
        if (getWorld().isClient || isRemoved()) return;
        if (hit instanceof EntityHitResult e && e.getEntity() instanceof TargetEntity t)
            t.damage(getDamageSources().explosion(this, getOwner()), DAMAGE[kind]);
        explode();
    }

    private void explode() {
        discard();
        getWorld().createExplosion(this, getDamageSources().explosion(this, getOwner()), null,
                getX(), getY(), getZ(), POWER[kind], false, World.ExplosionSourceType.NONE);
    }
}
