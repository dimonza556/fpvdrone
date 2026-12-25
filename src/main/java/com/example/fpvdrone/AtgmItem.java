package com.example.fpvdrone;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;

// ПТУР: выстрел и наведение взглядом, технику уничтожает с одного попадания
public class AtgmItem extends Item {
    public AtgmItem(Settings settings) { super(settings); }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        user.getItemCooldownManager().set(this, 100);
        if (!world.isClient) {
            MissileEntity.launch(user, MissileEntity.ATGM, 0);
            user.sendMessage(Text.literal("ПТУР пущен: держи прицел на цели"), true);
        }
        return TypedActionResult.success(stack, world.isClient);
    }
}
