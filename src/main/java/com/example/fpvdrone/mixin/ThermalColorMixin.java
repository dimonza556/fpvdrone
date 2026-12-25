package com.example.fpvdrone.mixin;

import com.example.fpvdrone.client.Thermal;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public class ThermalColorMixin {
    @Inject(method = "getTeamColorValue", at = @At("HEAD"), cancellable = true)
    private void heat(CallbackInfoReturnable<Integer> cir) {
        Entity e = (Entity) (Object) this;
        if (e.getWorld().isClient && Thermal.sees(e)) cir.setReturnValue(Thermal.color(e));
    }
}
