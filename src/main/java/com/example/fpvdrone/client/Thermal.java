package com.example.fpvdrone.client;

import com.example.fpvdrone.TargetEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;

// Что видит тепловизор: живые горячие, техника тёплая
public class Thermal {
    public static boolean sees(Entity e) {
        return DroneClient.drone != null && DroneClient.drone.kind() == 3
                && (e instanceof LivingEntity || e instanceof TargetEntity);
    }

    public static int color(Entity e) { return e instanceof LivingEntity ? 0xFFFFFF : 0xFF8000; }
}
