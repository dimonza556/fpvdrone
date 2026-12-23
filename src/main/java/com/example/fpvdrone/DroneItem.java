package com.example.fpvdrone;

import net.minecraft.item.Item;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.BlockPos;

public class DroneItem extends Item {
    public DroneItem(Settings settings) { super(settings); }

    @Override
    public ActionResult useOnBlock(ItemUsageContext ctx) {
        var world = ctx.getWorld();
        var player = ctx.getPlayer();
        if (player == null) return ActionResult.PASS;
        if (!world.isClient) {
            BlockPos pos = ctx.getBlockPos().offset(ctx.getSide());
            DroneEntity drone = new DroneEntity(DroneMod.DRONE_ENTITY, world);
            drone.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5,
                    player.getYaw(), 0);
            drone.setOwner(player.getUuid());
            world.spawnEntity(drone);
            ctx.getStack().decrement(1);
        }
        return ActionResult.success(world.isClient);
    }
}
