package com.example.fpvdrone;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.entity.*;
import net.minecraft.item.*;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.Comparator;

public class DroneMod implements ModInitializer {
    public static final double RANGE = 80;
    public static final Identifier TOGGLE = id("toggle"), CAMERA = id("camera"), INPUT = id("input");

    public static final EntityType<DroneEntity> DRONE_ENTITY = Registry.register(
            Registries.ENTITY_TYPE, id("drone"),
            FabricEntityTypeBuilder.<DroneEntity>create(SpawnGroup.MISC, DroneEntity::new)
                    .dimensions(EntityDimensions.fixed(0.6f, 0.3f))
                    .trackRangeChunks(8).trackedUpdateRate(1).build());

    public static final Item DRONE = Registry.register(Registries.ITEM, id("drone"),
            new DroneItem(new Item.Settings().maxCount(1)));
    public static final Item HELMET = Registry.register(Registries.ITEM, id("helmet"),
            new HelmetItem(new Item.Settings().maxCount(1)));

    public static Identifier id(String path) { return new Identifier("fpvdrone", path); }

    @Override
    public void onInitialize() {
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(g -> {
            g.add(DRONE);
            g.add(HELMET);
        });

        // Игрок нажал R: ищем его ближайший дрон
        ServerPlayNetworking.registerGlobalReceiver(TOGGLE, (server, player, handler, buf, sender) ->
                server.execute(() -> {
                    if (!player.getEquippedStack(EquipmentSlot.HEAD).isOf(HELMET)) return;
                    var drones = player.getWorld().getEntitiesByClass(DroneEntity.class,
                            player.getBoundingBox().expand(RANGE),
                            d -> d.isOwner(player) && d.distanceTo(player) <= RANGE);
                    var drone = drones.stream()
                            .min(Comparator.comparingDouble(d -> d.squaredDistanceTo(player)));
                    if (drone.isEmpty()) {
                        player.sendMessage(Text.translatable("msg.fpvdrone.none"), true);
                        return;
                    }
                    PacketByteBuf out = PacketByteBufs.create();
                    out.writeInt(drone.get().getId());
                    ServerPlayNetworking.send(player, CAMERA, out);
                }));

        ServerPlayNetworking.registerGlobalReceiver(INPUT, (server, player, handler, buf, sender) -> {
            int entityId = buf.readInt();
            float forward = buf.readFloat(), strafe = buf.readFloat(), up = buf.readFloat();
            float yaw = buf.readFloat(), pitch = buf.readFloat();
            server.execute(() -> {
                if (player.getWorld().getEntityById(entityId) instanceof DroneEntity d
                        && d.isOwner(player)
                        && player.getEquippedStack(EquipmentSlot.HEAD).isOf(HELMET)) {
                    d.control(forward, strafe, up, yaw, pitch);
                }
            });
        });
    }
}
