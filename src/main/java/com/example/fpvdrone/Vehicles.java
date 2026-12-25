package com.example.fpvdrone;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

// Оружие техники. Виды: джип, пикап, грузовик, БТР, БМП, танк, САУ, РСЗО, бензовоз, РЭБ
public class Vehicles {
    public static final Identifier FIRE = DroneMod.id("vfire");
    // основное орудие (-1 нет), пулемёт, перезарядка орудия в тиках, скорость
    private static final int[] MAIN = {MissileEntity.ROCKET, MissileEntity.ROCKET, -1, MissileEntity.AUTO,
            MissileEntity.AUTO, MissileEntity.SHELL, MissileEntity.BIG, MissileEntity.ROCKET, -1, -1};
    private static final boolean[] MG = {true, true, true, true, true, true, false, true, false, true};
    private static final int[] RELOAD = {60, 60, 0, 10, 8, 60, 100, 8, 0, 0};
    static final float[] SPEED = {0.6f, 0.55f, 0.4f, 0.4f, 0.4f, 0.3f, 0.25f, 0.35f, 0.4f, 0.4f};

    static void init() {
        ServerPlayNetworking.registerGlobalReceiver(FIRE, (server, player, handler, buf, sender) -> {
            boolean main = buf.readBoolean(), mg = buf.readBoolean();
            server.execute(() -> {
                if (!(player.getVehicle() instanceof TargetEntity v) || v.kind() > 9 || !player.isAlive()) return;
                int k = v.kind();
                ServerWorld world = player.getServerWorld();
                if (main && MAIN[k] >= 0 && v.age >= v.nextMain) {
                    v.nextMain = v.age + RELOAD[k];
                    MissileEntity.launch(player, MAIN[k], k == 7 ? 3 : 0.3f);
                    if (RELOAD[k] > 20) player.sendMessage(Text.literal("Перезарядка орудия..."), true);
                }
                if (mg && MG[k] && v.age >= v.nextMg) {
                    v.nextMg = v.age + 3;
                    Gun.fire(world, player, 0, 1.5f, 96, 4);
                    world.playSound(null, player.getBlockPos(), Combat.RIFLE_SHOT, SoundCategory.PLAYERS, 1.5f, 0.8f);
                }
            });
        });
    }
}
