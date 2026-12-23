package com.example.fpvdrone.mixin;

import com.example.fpvdrone.client.DroneClient;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class HandMixin {
    @Inject(method = "renderHand", at = @At("HEAD"), cancellable = true)
    private void fpv$hideHand(CallbackInfo ci) {
        if (DroneClient.drone != null) ci.cancel();
    }
}
