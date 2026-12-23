package com.example.fpvdrone.mixin;

import com.example.fpvdrone.client.DroneClient;
import com.example.fpvdrone.client.DroneTricks;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class TiltMixin {
    @Inject(method = "tiltViewWhenHurt", at = @At("HEAD"))
    private void fpv$tilt(MatrixStack matrices, float tickDelta, CallbackInfo ci) {
        if (DroneClient.drone == null) return;
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(DroneTricks.roll(tickDelta)));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(DroneTricks.flip(tickDelta)));
    }
}
