package com.example.fpvdrone.client;

import com.example.fpvdrone.DroneEntity;
import com.example.fpvdrone.DroneMod;
import net.minecraft.client.sound.MovingSoundInstance;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.sound.SoundCategory;

// Жужжание мотора: громче в полёте, выше на скорости
public class DroneSound extends MovingSoundInstance {
    private final DroneEntity drone;
    private double lx, ly, lz;

    public DroneSound(DroneEntity d) {
        super(DroneMod.BUZZ, SoundCategory.NEUTRAL, SoundInstance.createRandom());
        drone = d;
        repeat = true;
        repeatDelay = 0;
        volume = 0;
        x = lx = d.getX();
        y = ly = d.getY();
        z = lz = d.getZ();
    }

    @Override
    public boolean shouldAlwaysPlay() { return true; }

    @Override
    public void tick() {
        if (drone.isRemoved()) {
            setDone();
            return;
        }
        x = drone.getX();
        y = drone.getY();
        z = drone.getZ();
        float speed = (float) Math.sqrt((x - lx) * (x - lx) + (y - ly) * (y - ly) + (z - lz) * (z - lz));
        lx = x;
        ly = y;
        lz = z;
        boolean on = drone.piloted || speed > 0.02f;
        volume += ((on ? 0.7f : 0f) - volume) * 0.2f;
        pitch += (0.9f + Math.min(speed, 1f) * 0.7f - pitch) * 0.2f;
    }
}
