package com.example.fpvdrone;

import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

// Лента убийств: кто, чем, кого
public class KillFeed {
    public static final Identifier ID = DroneMod.id("kill");

    static void init() {
        ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((world, killer, victim) -> {
            if (victim instanceof SoldierEntity || victim instanceof PlayerEntity
                    || victim instanceof HostileEntity)
                send(world, killer, victim.getRecentDamageSource(), victim);
        });
    }

    static void send(ServerWorld world, Entity killer, DamageSource source, Entity victim) {
        String weapon = "взрыв";
        Entity direct = source == null ? null : source.getSource();
        if (direct instanceof DroneEntity) weapon = "FPV-дрон";
        else if (direct instanceof GrenadeEntity) weapon = "граната";
        else if (direct instanceof MissileEntity) weapon = "ракета";
        else if (direct instanceof TargetEntity t) weapon = t.def().name();
        else if (killer instanceof TargetEntity t) weapon = t.def().name() + ": турель";
        else if (killer instanceof SoldierEntity s)
            weapon = new String[]{"автомат", "пулемёт", "снайперка", "гранатомёт", "пистолет"}[s.role()];
        else if (killer instanceof PlayerEntity p)
            weapon = p.getMainHandStack().isOf(War.RIFLE) ? "автомат"
                    : p.getMainHandStack().isOf(War.SNIPER) ? "снайперка" : "рукопашная";

        Battle.reward(killer, victim);
        Battle.death(victim);
        for (ServerPlayerEntity player : world.getPlayers()) {
            var out = PacketByteBufs.create();
            out.writeText(name(killer));
            out.writeString(weapon);
            out.writeText(name(victim));
            out.writeBoolean(killer == player);
            ServerPlayNetworking.send(player, ID, out);
        }
    }

    private static Text name(Entity e) {
        if (e instanceof SoldierEntity s)
            return Text.literal(Defs.ROLES[s.role()]).formatted(s.side() == 0 ? Formatting.RED : Formatting.BLUE);
        if (e instanceof TargetEntity t) return Text.literal(t.def().name()).formatted(Formatting.GOLD);
        if (e instanceof PlayerEntity) return e.getName().copy().formatted(Formatting.AQUA);
        return e.getName().copy().formatted(Formatting.GRAY);
    }
}
