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
    private LivingEntity aimed; // в кого целится
    private int readyAt, lastSeen, nextGrenade;
    private boolean follow;
    private BlockPos order;

    public boolean hasOrder() { return order != null; }

    public void command(int command, BlockPos goal) {
        follow = command == Battle.FOLLOW;
        order = command == Battle.MOVE ? goal : null;
        if (command == Battle.HOLD) getNavigation().stop();
    }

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
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 64);
    }

    public int side() { return dataTracker.get(SIDE); }
    public void setSide(int s) { dataTracker.set(SIDE, s); }

    @Override
    public void tickMovement() {
        super.tickMovement();
        if (!getWorld().isClient && getMainHandStack().isEmpty()) {
            equipStack(EquipmentSlot.MAINHAND, new ItemStack(War.RIFLE));
            setEquipmentDropChance(EquipmentSlot.MAINHAND, 1f);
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
        goalSelector.add(0, new SwimGoal(this));
        goalSelector.add(0, new TakeCoverGoal());
        goalSelector.add(1, new RetreatGoal());
        goalSelector.add(1, new OrderGoal());
        goalSelector.add(2, new MedicGoal());
        goalSelector.add(2, new CombatGoal());
        goalSelector.add(3, new FollowGoal());
        goalSelector.add(5, new LookAroundGoal(this));
        targetSelector.add(1, new ActiveTargetGoal<>(this, LivingEntity.class, 10, true, false, this::isEnemy));
        // красные атакуют игрока (в творческом режиме игра этого не даст)
        targetSelector.add(1, new ActiveTargetGoal<>(this, PlayerEntity.class, 10, true, false,
                p -> p instanceof PlayerEntity pl && Battle.team(pl) != side()));
    }

    // получил пулю: сразу отвечает и поднимает тревогу у своих
    @Override
    public boolean damage(net.minecraft.entity.damage.DamageSource source, float amount) {
        boolean hurt = super.damage(source, amount);
        if (hurt && !getWorld().isClient && source.getAttacker() instanceof LivingEntity a && isFoe(a)) {
            setTarget(a);
            for (SoldierEntity s : getWorld().getEntitiesByClass(SoldierEntity.class, getBoundingBox().expand(24),
                    o -> o.side() == side() && o.getTarget() == null))
                s.setTarget(a);
        }
        return hurt;
    }

    private boolean isFoe(LivingEntity e) {
        if (e instanceof PlayerEntity p) return Battle.team(p) != side() && !p.isCreative() && !p.isSpectator();
        return isEnemy(e);
    }

    // бой: держит дистанцию, смещается вбок, ищет позицию, если цель не видна
    private class CombatGoal extends Goal {
        private int strafe = 1, unseen, flankUntil, nextFlank;

        CombatGoal() { setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK)); }

        @Override
        public boolean canStart() { return getTarget() != null && getTarget().isAlive(); }

        @Override
        public boolean shouldRunEveryTick() { return true; }

        @Override
        public void stop() { getNavigation().stop(); }

        @Override
        public void tick() {
            LivingEntity t = getTarget();
            if (t == null) return;
            getLookControl().lookAt(t, 12, 12);
            boolean sees = canSee(t);
            double range = role() == 2 ? 40 : 20;
            unseen = sees ? 0 : unseen + 1;
            // засел за укрытием: кидаем гранату
            if (role() == 0 && unseen > 25 && age >= nextGrenade && distanceTo(t) > 6 && distanceTo(t) < 22) throwGrenade(t);
            // каждый третий обходит с фланга
            if (sees && role() != 2 && getId() % 3 == 0 && distanceTo(t) > 12 && age >= nextFlank) {
                Vec3d to = t.getPos().subtract(getPos()).multiply(1, 0, 1).normalize();
                Vec3d spot = t.getPos().add(new Vec3d(-to.z, 0, to.x).multiply(getId() % 2 == 0 ? 10 : -10))
                        .subtract(to.multiply(6));
                getNavigation().startMovingTo(spot.x, spot.y, spot.z, 1.3);
                flankUntil = age + 60;
                nextFlank = age + 300;
            }
            if (age < flankUntil && !getNavigation().isIdle()) {
                if (sees) attack(t, 1);
                return;
            }
            if (!sees || distanceTo(t) > range) {
                if (age % 10 == 0) getNavigation().startMovingTo(t, 1.3);
            } else {
                getNavigation().stop();
                if (age % 30 == 0 && random.nextBoolean()) strafe = -strafe;
                getMoveControl().strafeTo(distanceTo(t) < 8 ? -0.6f : 0, strafe * 0.4f);
                setYaw(getHeadYaw());
                setBodyYaw(getHeadYaw());
            }
            if (sees) attack(t, 1);
        }
    }

    private void throwGrenade(LivingEntity t) {
        nextGrenade = age + 300;
        if (!getWorld().getEntitiesByClass(SoldierEntity.class, t.getBoundingBox().expand(5),
                o -> o.side() == side()).isEmpty()) return; // своих не подрываем
        GrenadeEntity g = new GrenadeEntity(this, getWorld());
        double dx = t.getX() - getX(), dz = t.getZ() - getZ();
        g.setVelocity(dx, t.getY() - getEyeY() + Math.hypot(dx, dz) * 0.35, dz, 0.85f, 5);
        getWorld().spawnEntity(g);
    }

    private SoldierEntity closestMedic() {
        return getWorld().getEntitiesByClass(SoldierEntity.class, getBoundingBox().expand(24),
                        o -> o != this && o.isAlive() && o.side() == side() && o.role() == 4).stream()
                .min(java.util.Comparator.comparingDouble(this::squaredDistanceTo)).orElse(null);
    }

    // медик бежит к раненому и лечит
    private class MedicGoal extends Goal {
        private SoldierEntity patient;
        private int cooldown;

        MedicGoal() { setControls(EnumSet.of(Goal.Control.MOVE)); }

        @Override
        public boolean canStart() {
            if (role() != 4 || age < cooldown) return false;
            patient = getWorld().getEntitiesByClass(SoldierEntity.class, getBoundingBox().expand(20),
                            o -> o != SoldierEntity.this && o.isAlive() && o.side() == side() && o.getHealth() < 14).stream()
                    .min(java.util.Comparator.comparingDouble(SoldierEntity.this::squaredDistanceTo)).orElse(null);
            return patient != null;
        }

        @Override
        public boolean shouldContinue() { return patient.isAlive() && patient.getHealth() < 18 && age >= cooldown; }

        @Override
        public boolean shouldRunEveryTick() { return true; }

        @Override
        public void tick() {
            if (squaredDistanceTo(patient) > 6) {
                if (age % 10 == 0) getNavigation().startMovingTo(patient, 1.3);
            } else {
                patient.heal(8);
                cooldown = age + 40;
            }
        }
    }

    // тяжело ранен: отбегает от противника и отлёживается
    private class RetreatGoal extends Goal {
        private int cooldown;

        RetreatGoal() { setControls(EnumSet.of(Goal.Control.MOVE)); }

        @Override
        public boolean canStart() {
            if (age < cooldown || getHealth() > 7 || getTarget() == null) return false;
            SoldierEntity medic = role() == 4 ? null : closestMedic();
            if (medic != null) {
                for (var p : getWorld().getPlayers()) if (Battle.team(p) == side() && squaredDistanceTo(p) < 256)
                    p.sendMessage(Text.literal("Боец: «Медика!»"), true);
            }
            Vec3d away = medic != null ? medic.getPos()
                    : NoPenaltyTargeting.findFrom(SoldierEntity.this, 16, 7, getTarget().getPos());
            return away != null && getNavigation().startMovingTo(away.x, away.y, away.z, 1.5);
        }

        @Override
        public boolean shouldContinue() { return !getNavigation().isIdle(); }

        @Override
        public void stop() {
            cooldown = age + 200;
            heal(4);
        }
    }

    private boolean isEnemy(LivingEntity e) {
        if (e instanceof SoldierEntity s) return s.side() != side();
        if (e instanceof HostileEntity) return true;
        // синие защищают игрока от любого, кто на него напал
        return e instanceof MobEntity m && m.getTarget() instanceof PlayerEntity p && Battle.team(p) == side();
    }

    // Shift + правый клик по синему: идти за мной / стоять
    @Override
    protected ActionResult interactMob(PlayerEntity player, Hand hand) {
        if (side() != Battle.team(player) || !player.isSneaking()) return super.interactMob(player, hand);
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
            if (!follow) return false;
            leader = getWorld().getClosestPlayer(SoldierEntity.this, 48);
            return leader != null && Battle.team(leader) == side() && squaredDistanceTo(leader) > 25;
        }

        @Override
        public boolean shouldRunEveryTick() { return true; }

        @Override
        public void tick() {
            if (age % 10 != 0) return;
            float yaw = leader.getYaw() * net.minecraft.util.math.MathHelper.RADIANS_PER_DEGREE;
            Vec3d look = new Vec3d(-Math.sin(yaw), 0, Math.cos(yaw)), right = new Vec3d(-look.z, 0, look.x);
            int slot = getId() % 6;
            Vec3d spot = leader.getPos().subtract(look.multiply(2 + slot / 2 * 2))
                    .add(right.multiply((slot % 2 == 0 ? 1 : -1) * (2 + slot / 2)));
            if (squaredDistanceTo(spot) > 4) getNavigation().startMovingTo(spot.x, spot.y, spot.z, 1.3);
        }
    }

    // марш по приказу: путь строится кусками, препятствия обходятся, огонь на ходу
    private class OrderGoal extends Goal {
        private int fails;

        OrderGoal() { setControls(EnumSet.of(Goal.Control.MOVE)); }

        @Override
        public boolean canStart() { return order != null; }

        @Override
        public void start() { fails = 0; }

        @Override
        public boolean shouldRunEveryTick() { return true; }

        @Override
        public void tick() {
            LivingEntity target = getTarget();
            if (target != null && target.isAlive()) attack(target, 1);
            if (order == null || age % 10 != 0) return;
            double dx = order.getX() + 0.5 - getX(), dz = order.getZ() + 0.5 - getZ();
            double dist = Math.hypot(dx, dz);
            if (dist < 3) {
                order = null;
                getNavigation().stop();
                return;
            }
            // если прямой путь не найден, пробуем взять левее и правее
            double step = Math.min(dist, 20);
            double angle = Math.atan2(dz, dx) + new double[]{0, 0.8, -0.8, 1.5, -1.5}[fails % 5];
            int x = (int) Math.floor(getX() + Math.cos(angle) * step);
            int z = (int) Math.floor(getZ() + Math.sin(angle) * step);
            int y = getWorld().getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (getNavigation().startMovingTo(x + 0.5, y, z + 0.5, 1.2)) {
                if (getVelocity().horizontalLengthSquared() < 0.001) fails++;
            } else if (++fails > 20) {
                order = null; // пути нет
            }
        }
    }

    // красные прячутся под крышу от летящего дрона, а если крыши нет, разбегаются
    private class TakeCoverGoal extends Goal {
        private Vec3d spot;

        TakeCoverGoal() { setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK)); }

        @Override
        public boolean canStart() {
            if (age % 5 != 0) return false;
            var drones = getWorld().getEntitiesByClass(DroneEntity.class, getBoundingBox().expand(32),
                    d -> d.isFlying() && getWorld().getPlayers().stream()
                            .anyMatch(p -> d.isOwner(p) && Battle.team(p) != side()));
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

    // выстрел: сначала реакция на новую цель, потом стрельба с промахами
    @Override
    public void attack(LivingEntity target, float pull) {
        int r = role();
        if (!canSee(target)) return;
        // новая цель или пропадала из виду: около секунды на реакцию, снайперу дольше
        if (target != aimed || age - lastSeen > 20) {
            aimed = target;
            readyAt = age + new int[]{26, 16, 8}[Combat.skill] + random.nextInt(12) + (r == 2 ? 20 : 0);
        }
        lastSeen = age;
        if (age < readyAt || age < nextShot || r != 2 && distanceTo(target) > 28) return;
        nextShot = age + new int[]{30, 10, 80, 90, 40}[r] + random.nextInt(8);
        playSound(r == 2 ? Combat.SNIPER_SHOT : Combat.RIFLE_SHOT, 1.5f, r == 4 ? 1.4f : 1f);
        if (getWorld() instanceof net.minecraft.server.world.ServerWorld sw) {
            Vec3d m = getEyePos().add(getRotationVec(1).multiply(0.9)).add(0, -0.3, 0);
            sw.spawnParticles(net.minecraft.particle.ParticleTypes.SMALL_FLAME, m.x, m.y, m.z, 3, 0.04, 0.04, 0.04, 0.01);
        }
        if (r == 3) { // гранатомёт ложится рядом, а не точно в цель
            getWorld().createExplosion(this, target.getX() + random.nextGaussian() * 2, target.getY(),
                    target.getZ() + random.nextGaussian() * 2, 1.8f, false, World.ExplosionSourceType.NONE);
            return;
        }
        float chance = new float[]{0.35f, 0.2f, 0.45f, 0, 0.3f}[r];
        if (r != 2) chance *= 1 - distanceTo(target) / 50; // вдали мажут чаще
        boolean moving = target instanceof PlayerEntity p ? Gun.movement(p) > 0.3f
                : target.getVelocity().horizontalLengthSquared() > 0.003;
        if (moving) chance *= 0.5f;
        chance *= new float[]{0.6f, 1f, 1.5f}[Combat.skill];
        if (random.nextFloat() < chance)
            target.damage(getDamageSources().mobAttack(this), new float[]{3, 2, 10, 0, 2}[r]);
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
