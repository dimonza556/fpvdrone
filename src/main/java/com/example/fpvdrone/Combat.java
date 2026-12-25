package com.example.fpvdrone;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

// Всё, что делает бой ощутимым: звуки, маркер попадания, откуда стреляют, перезарядка, сложность ботов
public class Combat {
    public static final Identifier HIT = DroneMod.id("hit"), HURT = DroneMod.id("hurt"),
            RELOAD = DroneMod.id("reload"), SKILL = DroneMod.id("skill");
    public static final SoundEvent RIFLE_SHOT = sound("rifle"), SNIPER_SHOT = sound("sniper");
    public static int skill = 1; // 0 лёгкие, 1 средние, 2 сложные

    private static SoundEvent sound(String name) {
        return Registry.register(Registries.SOUND_EVENT, DroneMod.id(name), SoundEvent.of(DroneMod.id(name)));
    }

    static void init() {
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            Entity a = source.getAttacker();
            if (entity instanceof ServerPlayerEntity p && a != null && a != p) {
                var out = PacketByteBufs.create();
                out.writeDouble(a.getX());
                out.writeDouble(a.getZ());
                ServerPlayNetworking.send(p, HURT, out);
            }
            return true;
        });
        ServerPlayNetworking.registerGlobalReceiver(RELOAD, (server, player, handler, buf, sender) ->
                server.execute(() -> reload(player)));
        ServerPlayNetworking.registerGlobalReceiver(SKILL, (server, player, handler, buf, sender) -> {
            int s = buf.readInt();
            server.execute(() -> {
                if (player.isCreative()) skill = Math.max(0, Math.min(2, s));
            });
        });
    }

    private static void reload(PlayerEntity p) {
        ItemStack stack = p.getMainHandStack();
        int time = stack.isOf(War.RIFLE) ? 50 : stack.isOf(War.SNIPER) ? 70 : 0;
        if (time == 0 || p.getItemCooldownManager().isCoolingDown(stack.getItem())
                || stack.getOrCreateNbt().getInt("Shots") == 0) return;
        stack.getOrCreateNbt().putInt("Shots", 0);
        p.getItemCooldownManager().set(stack.getItem(), time);
    }

    static void marker(PlayerEntity p, boolean head, boolean kill) {
        if (!(p instanceof ServerPlayerEntity sp)) return;
        var out = PacketByteBufs.create();
        out.writeBoolean(head);
        out.writeBoolean(kill);
        ServerPlayNetworking.send(sp, HIT, out);
    }
}
