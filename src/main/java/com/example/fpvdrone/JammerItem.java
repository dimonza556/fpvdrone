package com.example.fpvdrone;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

// Антидроновое ружьё: глушит чужой дрон, на который смотришь, и тот падает
public class JammerItem extends Item {
    public JammerItem(Settings settings) { super(settings); }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        user.getItemCooldownManager().set(this, 40);
        if (world instanceof ServerWorld server) {
            Vec3d eye = user.getEyePos(), look = user.getRotationVec(1);
            var drones = server.getEntitiesByClass(DroneEntity.class, user.getBoundingBox().expand(48),
                    d -> !d.isOwner(user) && d.getPos().subtract(eye).normalize().dotProduct(look) > 0.97
                            && user.canSee(d));
            drones.forEach(d -> d.jam(100));
            for (int i = 2; i < 20; i += 2) {
                Vec3d p = eye.add(look.multiply(i));
                server.spawnParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 2, 0.1, 0.1, 0.1, 0);
            }
            user.sendMessage(Text.literal(drones.isEmpty() ? "Чужих дронов в прицеле нет" : "Дрон подавлен"), true);
        }
        return TypedActionResult.success(stack, world.isClient);
    }
}
