package com.example.fpvdrone.mixin;

import com.example.fpvdrone.TargetEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// В технике кнопки мыши стреляют из неё, а не из предмета в руке. Плюс контуры тепловизора
@Mixin(MinecraftClient.class)
public class VehicleMixin {
    @Shadow public ClientPlayerEntity player;

    @Inject(method = "doAttack", at = @At("HEAD"), cancellable = true)
    private void attack(CallbackInfoReturnable<Boolean> cir) {
        if (player != null && player.getVehicle() instanceof TargetEntity) cir.setReturnValue(false);
    }

    @Inject(method = "doItemUse", at = @At("HEAD"), cancellable = true)
    private void use(CallbackInfo ci) {
        if (player != null && player.getVehicle() instanceof TargetEntity) ci.cancel();
    }

    @Inject(method = "handleBlockBreaking", at = @At("HEAD"), cancellable = true)
    private void breaking(boolean pressed, CallbackInfo ci) {
        if (player != null && player.getVehicle() instanceof TargetEntity) ci.cancel();
    }

    @Inject(method = "hasOutline", at = @At("HEAD"), cancellable = true)
    private void thermal(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (com.example.fpvdrone.client.Thermal.sees(entity)) cir.setReturnValue(true);
    }
}
