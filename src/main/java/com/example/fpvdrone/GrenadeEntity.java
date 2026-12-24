package com.example.fpvdrone;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.projectile.thrown.ThrownItemEntity;
import net.minecraft.item.Item;
import net.minecraft.util.hit.HitResult;
import net.minecraft.world.World;

// Ручная граната: взрывается при ударе, блоки не ломает
public class GrenadeEntity extends ThrownItemEntity {
    public GrenadeEntity(EntityType<? extends ThrownItemEntity> type, World world) { super(type, world); }

    public GrenadeEntity(LivingEntity owner, World world) { super(War.GRENADE_ENTITY, owner, world); }

    @Override
    protected Item getDefaultItem() { return War.GRENADE; }

    @Override
    protected void onCollision(HitResult hit) {
        super.onCollision(hit);
        if (getWorld().isClient || isRemoved()) return;
        discard();
        getWorld().createExplosion(this, getDamageSources().explosion(this, getOwner()), null,
                getX(), getY(), getZ(), 2.5f, false, World.ExplosionSourceType.NONE);
    }
}
