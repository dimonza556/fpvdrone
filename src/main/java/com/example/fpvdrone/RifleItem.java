package com.example.fpvdrone;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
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
            // как в CS: первые пули точные, потом ствол задирает и растёт разброс
            long now = world.getTime();
            var nbt = stack.getOrCreateNbt();
            float heat = Math.max(0, nbt.getFloat("Heat") - Math.max(0, now - nbt.getLong("Last") - 4) * 0.6f);
            float spread = 0.2f + Math.min(heat, 12) * 0.35f + Gun.movement(user) * 4;
            if (user.isSneaking()) spread *= 0.6f;
            if (!user.isOnGround()) spread += 8;
            Gun.fire(server, user, Math.min(heat, 10) * 0.6f, spread, 64, 5);
            nbt.putFloat("Heat", heat + 1);
            nbt.putLong("Last", now);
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
