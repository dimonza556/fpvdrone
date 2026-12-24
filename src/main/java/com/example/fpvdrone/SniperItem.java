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

// Снайперка: Shift = прицел, правая кнопка = выстрел, 5 патронов
public class SniperItem extends Item {
    public SniperItem(Settings settings) { super(settings); }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (user.getItemCooldownManager().isCoolingDown(this)) return TypedActionResult.fail(stack);
        if (world instanceof ServerWorld server) {
            int shots = stack.getOrCreateNbt().getInt("Shots") + 1;
            // без прицела, на бегу и в прыжке почти не попасть
            float spread = (user.isSneaking() ? 0 : 6) + Gun.movement(user) * 5;
            if (!user.isOnGround()) spread += 12;
            Gun.fire(server, user, 0, spread, 160, 24);
            world.playSound(null, user.getBlockPos(), SoundEvents.ENTITY_FIREWORK_ROCKET_LARGE_BLAST,
                    SoundCategory.PLAYERS, 2f, 0.6f);
            int cooldown = 30;
            if (shots >= 5) {
                shots = 0;
                cooldown = 70;
            }
            user.getItemCooldownManager().set(this, cooldown);
            stack.getOrCreateNbt().putInt("Shots", shots);
            user.sendMessage(Text.literal("Патроны: " + (5 - shots) + " / 5"), true);
        }
        return TypedActionResult.consume(stack);
    }
}
