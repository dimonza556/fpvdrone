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
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;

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
            new DroneItem(new Item.Settings().maxCount(1), 0));
    public static final Item RACER = extra("racer", 1), CARGO = extra("cargo", 2), SCOUT = extra("scout", 3),
            ANTITANK = extra("antitank", 4),
            BOMBER = extra("bomber", 5);
    public static final Block GATE = Registry.register(Registries.BLOCK, id("gate"), new Block(
            AbstractBlock.Settings.create().noCollision().nonOpaque().breakInstantly().luminance(s -> 15)));
    public static final Item GATE_ITEM = Registry.register(Registries.ITEM, id("gate"),
            new BlockItem(GATE, new Item.Settings()));

    private static Item extra(String name, int kind) {
        return Registry.register(Registries.ITEM, id(name), new DroneItem(new Item.Settings().maxCount(1), kind));
    }

    public static Item drone(int kind) { return new Item[]{DRONE, RACER, CARGO, SCOUT, ANTITANK, BOMBER}[kind]; }
    public static final Item HELMET = Registry.register(Registries.ITEM, id("helmet"),
            new HelmetItem(new Item.Settings().maxCount(1)));

    public static final SoundEvent BUZZ = Registry.register(Registries.SOUND_EVENT, id("buzz"),
            SoundEvent.of(id("buzz")));

    public static Identifier id(String path) { return new Identifier("fpvdrone", path); }

    @Override
    public void onInitialize() {
        War.init();
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(g -> {
            g.add(DRONE);
            g.add(RACER);
            g.add(CARGO);
            g.add(SCOUT);
            g.add(ANTITANK);
            g.add(BOMBER);
            g.add(GATE_ITEM);
            g.add(HELMET);
        });

        // Игрок нажал R: ищем его ближайший дрон
        ServerPlayNetworking.registerGlobalReceiver(TOGGLE, (server, player, handler, buf, sender) ->
                server.execute(() -> {
                    if (!player.getEquippedStack(EquipmentSlot.HEAD).isOf(HELMET)) return;
                    var drones = player.getWorld().getEntitiesByClass(DroneEntity.class,
                            player.getBoundingBox().expand(120),
                            d -> d.isOwner(player) && d.distanceTo(player) <= d.range());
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
            boolean acro = buf.readBoolean(), boom = buf.readBoolean();
            server.execute(() -> {
                if (player.getWorld().getEntityById(entityId) instanceof DroneEntity d
                        && d.isOwner(player)
                        && player.getEquippedStack(EquipmentSlot.HEAD).isOf(HELMET)) {
                    d.acro = acro;
                    d.control(forward, strafe, up, yaw, pitch);
                    if (boom && d.kind() == 5) d.drop(player);
                    else if (boom) {
                        d.detonate();
                        return;
                    }
                    if (d.kind() == 3) player.addStatusEffect(
                            new StatusEffectInstance(StatusEffects.NIGHT_VISION, 240, 0, false, false));
                }
            });
        });
    }
}
