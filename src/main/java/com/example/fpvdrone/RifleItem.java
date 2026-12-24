package com.example.fpvdrone;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.Box;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

// Автомат: зажми правую кнопку, 30 патронов, потом перезарядка
public class RifleItem extends Item {
    public RifleItem(Settings settings) { super(settings); }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (user.getItemCooldownManager().isCoolingDown(this)) return TypedActionResult.fail(stack);
        if (world instanceof ServerWorld server) {
            int shots = stack.getOrCreateNbt().getInt("Shots") + 1;
            Vec3d from = user.getEyePos();
            Vec3d dir = user.getRotationVec(1);
            Vec3d to = world.raycast(new RaycastContext(from, from.add(dir.multiply(64)),
                    RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, user)).getPos();
            var hit = ProjectileUtil.raycast(user, from, to, new Box(from, to).expand(1),
                    e -> !e.isSpectator() && e.canHit(), from.squaredDistanceTo(to));
            if (hit != null) {
                if (hit.getEntity() instanceof LivingEntity l) l.timeUntilRegen = 0;
                hit.getEntity().damage(world.getDamageSources().playerAttack(user), 5);
                to = hit.getPos();
            }
            for (int i = 1; i < 12; i++) {
                Vec3d p = from.lerp(to, i / 12.0);
                server.spawnParticles(ParticleTypes.CRIT, p.x, p.y - 0.15, p.z, 1, 0, 0, 0, 0);
            }
            world.playSound(null, user.getBlockPos(), SoundEvents.ENTITY_FIREWORK_ROCKET_BLAST,
                    SoundCategory.PLAYERS, 1.5f, 1.3f);
            if (shots >= 30) {
                shots = 0;
                user.getItemCooldownManager().set(this, 50);
            }
            stack.getOrCreateNbt().putInt("Shots", shots);
            user.sendMessage(Text.literal("Патроны: " + (30 - shots) + " / 30"), true);
        }
        return TypedActionResult.consume(stack);
    }
}
