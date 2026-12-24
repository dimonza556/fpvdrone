package com.example.fpvdrone;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

public class WireBlock extends Block {
    public WireBlock(Settings settings) { super(settings); }

    @Override
    public void onEntityCollision(BlockState state, World world, BlockPos pos, Entity entity) {
        if (!(entity instanceof LivingEntity)) return;
        entity.slowMovement(state, new Vec3d(0.25, 0.05, 0.25));
        if (!world.isClient) entity.damage(world.getDamageSources().cactus(), 1);
    }
}
