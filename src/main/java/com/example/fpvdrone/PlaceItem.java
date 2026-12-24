package com.example.fpvdrone;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;

// Ставит объект, солдата или постройку прямо из инвентаря
public class PlaceItem extends Item {
    private final int code;
    private final String title;

    public PlaceItem(int code, String title) {
        super(new Item.Settings());
        this.code = code;
        this.title = title;
    }

    @Override
    public Text getName(ItemStack stack) { return Text.literal(title); }

    @Override
    public ActionResult useOnBlock(ItemUsageContext ctx) {
        if (ctx.getPlayer() instanceof ServerPlayerEntity p) {
            War.place(p, ctx.getBlockPos().offset(ctx.getSide()), code);
            if (!p.isCreative()) ctx.getStack().decrement(1);
        }
        return ActionResult.success(ctx.getWorld().isClient);
    }
}
