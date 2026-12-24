package com.example.fpvdrone;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.RangedAttackMob;
import net.minecraft.entity.ai.goal.*;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.data.*;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.sound.SoundEvents;
import net.minecraft.world.World;
import net.minecraft.entity.ai.NoPenaltyTargeting;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;

public class SoldierEntity extends PathAwareEntity implements RangedAttackMob {
    private static final TrackedData<Integer> SIDE =
            DataTracker.registerData(SoldierEntity.class, TrackedDataHandlerRegistry.INTEGER);

    private static final TrackedData<Integer> ROLE =
            DataTracker.registerData(SoldierEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private int nextShot;
    private boolean follow;

    public int role() { return dataTracker.get(ROLE); }
    public void setRole(int r) {
        dataTracker.set(ROLE, Math.max(0, Math.min(4, r)));
        setCustomName(net.minecraft.text.Text.literal(Defs.ROLES[role()]));
    }

    public SoldierEntity(EntityType<? extends PathAwareEntity> type, World world) {
        super(type, world);
        setPersistent();
    }

    public static DefaultAttributeContainer.Builder attributes() {
        return MobEntity.createMobAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 20)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.25)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 48);
    }

    public int side() { return dataTracker.get(SIDE); }
    public void setSide(int s) { dataTracker.set(SIDE, s); }

    @Override
    public void tickMovement() {
        super.tickMovement();
        if (!getWorld().isClient && getMainHandStack().isEmpty()) {
            equipStack(EquipmentSlot.MAINHAND, new ItemStack(War.RIFLE));
            setEquipmentDropChance(EquipmentSlot.MAINHAND, 0);
        }
    }

    @Override
    protected void initDataTracker() {
        super.initDataTracker();
        dataTracker.startTracking(SIDE, 0);
        dataTracker.startTracking(ROLE, 0);
    }

    @Override
    protected void initGoals() {
        goalSelector.add(0, new TakeCoverGoal());
        goalSelector.add(1, new ProjectileAttackGoal(this, 1.0, 5, 48f));
        goalSelector.add(3, new FollowGoal());
        goalSelector.add(5, new LookAroundGoal(this));
        targetSelector.add(1, new ActiveTargetGoal<>(this, LivingEntity.class, 10, true, false, this::isEnemy));
        // красные атакуют игрока (в творческом режиме игра этого не даст)
        targetSelector.add(1, new ActiveTargetGoal<>(this, PlayerEntity.class, 10, true, false, p -> side() == 0));
    }

    private boolean isEnemy(LivingEntity e) {
        if (e instanceof SoldierEntity s) return s.side() != side();
        if (e instanceof HostileEntity) return true;
        // синие защищают игрока от любого, кто на него напал
        return side() == 1 && e instanceof MobEntity m && m.getTarget() instanceof PlayerEntity;
    }

    // Shift + правый клик по синему: идти за мной / стоять
    @Override
    protected ActionResult interactMob(PlayerEntity player, Hand hand) {
        if (side() != 1 || !player.isSneaking()) return super.interactMob(player, hand);
        if (!getWorld().isClient) {
            follow = !follow;
            player.sendMessage(Text.literal(follow ? "Боец идёт за тобой" : "Боец держит позицию"), true);
        }
        return ActionResult.success(getWorld().isClient);
    }

    private class FollowGoal extends Goal {
        private PlayerEntity leader;

        FollowGoal() { setControls(EnumSet.of(Goal.Control.MOVE)); }

        @Override
        public boolean canStart() {
            if (!follow || side() != 1) return false;
            leader = getWorld().getClosestPlayer(SoldierEntity.this, 48);
            return leader != null && squaredDistanceTo(leader) > 25;
        }

        @Override
        public void tick() {
            if (age % 10 == 0) getNavigation().startMovingTo(leader, 1.2);
        }
    }

    // красные прячутся под крышу от летящего дрона, а если крыши нет, разбегаются
    private class TakeCoverGoal extends Goal {
        private Vec3d spot;

        TakeCoverGoal() { setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK)); }

        @Override
        public boolean canStart() {
            if (side() != 0 || age % 5 != 0) return false;
            var drones = getWorld().getEntitiesByClass(DroneEntity.class, getBoundingBox().expand(32),
                    DroneEntity::isFlying);
            if (drones.isEmpty()) return false;
            spot = null;
            double best = Double.MAX_VALUE;
            for (int i = 0; i < 150; i++) {
                BlockPos p = getBlockPos().add(random.nextInt(25) - 12, random.nextInt(9) - 6, random.nextInt(25) - 12);
                if (getWorld().isSkyVisible(p) || !getWorld().getBlockState(p).isAir()
                        || !getWorld().getBlockState(p.up()).isAir()
                        || !getWorld().getBlockState(p.down()).isOpaque()) continue;
                double d = p.getSquaredDistance(getPos());
                if (d < best) {
                    best = d;
                    spot = Vec3d.ofBottomCenter(p);
                }
            }
            if (spot == null) spot = NoPenaltyTargeting.findFrom(SoldierEntity.this, 16, 7, drones.get(0).getPos());
            return spot != null;
        }

        @Override
        public void start() { getNavigation().startMovingTo(spot.x, spot.y, spot.z, 1.5); }

        @Override
        public boolean shouldContinue() { return !getNavigation().isIdle(); }
    }

    // выстрел: мгновенное попадание, если цель видно
    @Override
    public void attack(LivingEntity target, float pull) {
        int r = role();
        if (age < nextShot || !canSee(target) || r != 2 && distanceTo(target) > 28) return;
        nextShot = age + new int[]{20, 6, 50, 70, 30}[r];
        playSound(SoundEvents.ENTITY_FIREWORK_ROCKET_BLAST, 1.5f, r == 2 ? 0.8f : 1.4f);
        if (r == 3) {
            getWorld().createExplosion(this, target.getX(), target.getY(), target.getZ(), 1.8f, false,
                    World.ExplosionSourceType.NONE);
        } else if (random.nextFloat() < (r == 2 ? 0.8f : 0.6f)) {
            target.damage(getDamageSources().mobAttack(this), new float[]{4, 2, 14, 0, 2}[r]);
        }
    }

    // медик подлечивает своих
    @Override
    protected void mobTick() {
        super.mobTick();
        if (role() != 4 || age % 40 != 0) return;
        for (SoldierEntity s : getWorld().getEntitiesByClass(SoldierEntity.class, getBoundingBox().expand(6),
                o -> o.side() == side())) s.heal(3);
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putInt("Side", side());
        nbt.putInt("Role", role());
        nbt.putBoolean("Follow", follow);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        setSide(nbt.getInt("Side"));
        setRole(nbt.getInt("Role"));
        follow = nbt.getBoolean("Follow");
    }
}
