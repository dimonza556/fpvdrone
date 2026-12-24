package com.example.fpvdrone;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;

// Правая кнопка: бросить гранату
public class GrenadeItem extends Item {
    public GrenadeItem(Settings settings) { super(settings); }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        world.playSound(null, user.getBlockPos(), SoundEvents.ENTITY_SNOWBALL_THROW,
                SoundCategory.PLAYERS, 0.8f, 0.6f);
        user.getItemCooldownManager().set(this, 20);
        if (!world.isClient) {
            GrenadeEntity grenade = new GrenadeEntity(user, world);
            grenade.setVelocity(user, user.getPitch(), user.getYaw(), -10, 1.0f, 1.0f);
            world.spawnEntity(grenade);
        }
        if (!user.isCreative()) stack.decrement(1);
        return TypedActionResult.success(stack, world.isClient);
    }
}
