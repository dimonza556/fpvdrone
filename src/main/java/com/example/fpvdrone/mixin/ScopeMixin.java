package com.example.fpvdrone.mixin;

import com.example.fpvdrone.War;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Прицел снайперки: приближение, пока зажат Shift
@Mixin(AbstractClientPlayerEntity.class)
public class ScopeMixin {
    @Inject(method = "getFovMultiplier", at = @At("RETURN"), cancellable = true)
    private void scope(CallbackInfoReturnable<Float> cir) {
        AbstractClientPlayerEntity p = (AbstractClientPlayerEntity) (Object) this;
        if (p.isSneaking() && p.getMainHandStack().isOf(War.SNIPER)) cir.setReturnValue(0.2f);
    }
}
