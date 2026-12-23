package com.example.fpvdrone.mixin;

import com.example.fpvdrone.client.DroneClient;
import net.minecraft.client.input.Input;
import net.minecraft.client.input.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Пока летим, тело игрока стоит на месте
@Mixin(KeyboardInput.class)
public class InputMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void fpv$freeze(CallbackInfo ci) {
        if (DroneClient.drone == null) return;
        Input in = (Input) (Object) this;
        in.movementForward = 0;
        in.movementSideways = 0;
        in.jumping = false;
        in.sneaking = false;
    }
}
