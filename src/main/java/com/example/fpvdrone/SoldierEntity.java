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

public class SoldierEntity extends PathAwareEntity implements RangedAttackMob {
    private static final TrackedData<Integer> SIDE =
            DataTracker.registerData(SoldierEntity.class, TrackedDataHandlerRegistry.INTEGER);

    public SoldierEntity(EntityType<? extends PathAwareEntity> type, World world) {
        super(type, world);
        setPersistent();
    }

    public static DefaultAttributeContainer.Builder attributes() {
        return MobEntity.createMobAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 20)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.25)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 40);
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
    }

    @Override
    protected void initGoals() {
        goalSelector.add(1, new ProjectileAttackGoal(this, 1.0, 20, 24f));
        goalSelector.add(5, new LookAroundGoal(this));
        targetSelector.add(1, new ActiveTargetGoal<>(this, LivingEntity.class, 10, true, false,
                e -> e instanceof HostileEntity || e instanceof SoldierEntity s && s.side() != side()));
    }

    // выстрел: мгновенное попадание, если цель видно
    @Override
    public void attack(LivingEntity target, float pull) {
        if (!canSee(target)) return;
        playSound(SoundEvents.ENTITY_FIREWORK_ROCKET_BLAST, 1.5f, 1.4f);
        if (random.nextFloat() < 0.6f) target.damage(getDamageSources().mobAttack(this), 4);
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putInt("Side", side());
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        setSide(nbt.getInt("Side"));
    }
}
