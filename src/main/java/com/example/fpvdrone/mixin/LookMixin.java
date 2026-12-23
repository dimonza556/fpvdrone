package com.example.fpvdrone.mixin;

import com.example.fpvdrone.client.DroneClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Мышь крутит камеру дрона, а не игрока
@Mixin(Entity.class)
public class LookMixin {
    @Inject(method = "changeLookDirection", at = @At("HEAD"), cancellable = true)
    private void fpv$look(double dx, double dy, CallbackInfo ci) {
        if (DroneClient.drone != null && (Object) this == MinecraftClient.getInstance().player) {
            DroneClient.drone.changeLookDirection(dx, dy);
            ci.cancel();
        }
    }
}
