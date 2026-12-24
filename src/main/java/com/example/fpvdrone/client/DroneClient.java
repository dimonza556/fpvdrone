package com.example.fpvdrone.client;

import com.example.fpvdrone.DroneEntity;
import com.example.fpvdrone.DroneMod;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.option.Perspective;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.util.math.MathHelper;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import org.lwjgl.glfw.GLFW;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.minecraft.client.render.RenderLayer;

public class DroneClient implements ClientModInitializer {
    public static DroneEntity drone; // null = не летим
    private static Perspective oldPerspective;

    @Override
    public void onInitializeClient() {
        WarClient.init();
        BlockRenderLayerMap.INSTANCE.putBlock(DroneMod.GATE, RenderLayer.getCutout());
        KeyBinding acroKey = bind("acro", GLFW.GLFW_KEY_V), rollKey = bind("roll", GLFW.GLFW_KEY_Z),
                flipKey = bind("flip", GLFW.GLFW_KEY_X);
        EntityRendererRegistry.register(DroneMod.DRONE_ENTITY, DroneRenderer::new);
        KeyBinding key = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.fpvdrone.toggle", GLFW.GLFW_KEY_R, "key.categories.gameplay"));

        ClientEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (entity instanceof DroneEntity d) MinecraftClient.getInstance().getSoundManager().play(new DroneSound(d));
        });

        ClientPlayNetworking.registerGlobalReceiver(DroneMod.CAMERA, (client, handler, buf, sender) -> {
            int id = buf.readInt();
            client.execute(() -> {
                if (client.world != null && client.world.getEntityById(id) instanceof DroneEntity d) start(client, d);
            });
        });

        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            while (key.wasPressed()) {
                if (drone != null) stop(client);
                else if (client.player != null) ClientPlayNetworking.send(DroneMod.TOGGLE, PacketByteBufs.create());
            }
            if (drone == null) return;
            var p = client.player;
            if (p == null || !p.isAlive() || drone.isRemoved() || drone.getWorld() != p.getWorld()
                    || !p.getEquippedStack(EquipmentSlot.HEAD).isOf(DroneMod.HELMET)) {
                stop(client);
                return;
            }
            DroneHud.tick(client, drone);
            DroneTricks.tick(client, drone, acroKey, rollKey, flipKey);
            var o = client.options;
            // во время полёта не бьём и ничего не используем
            boolean boom = false;
            while (o.attackKey.wasPressed()) boom = true; // левая кнопка мыши = подрыв
            while (o.useKey.wasPressed()) {}
            o.attackKey.setPressed(false);
            o.useKey.setPressed(false);

            var out = PacketByteBufs.create();
            out.writeInt(drone.getId());
            out.writeFloat(axis(o.forwardKey, o.backKey));
            out.writeFloat(axis(o.leftKey, o.rightKey));
            out.writeFloat(axis(o.jumpKey, o.sneakKey));
            out.writeFloat(drone.getYaw());
            out.writeFloat(drone.getPitch());
            out.writeBoolean(DroneTricks.acro);
            out.writeBoolean(boom);
            ClientPlayNetworking.send(DroneMod.INPUT, out);
        });

        HudRenderCallback.EVENT.register((ctx, delta) -> DroneHud.render(ctx));

        // Показываем своего персонажа со стороны
        WorldRenderEvents.AFTER_ENTITIES.register(w -> {
            var mc = MinecraftClient.getInstance();
            var p = mc.player;
            if (drone == null || p == null) return;
            float d = w.tickDelta();
            var cam = w.camera().getPos();
            var disp = mc.getEntityRenderDispatcher();
            disp.render(p,
                    MathHelper.lerp(d, p.lastRenderX, p.getX()) - cam.x,
                    MathHelper.lerp(d, p.lastRenderY, p.getY()) - cam.y,
                    MathHelper.lerp(d, p.lastRenderZ, p.getZ()) - cam.z,
                    p.getYaw(), d, w.matrixStack(), w.consumers(), disp.getLight(p, d));
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> stop(client)));
    }

    private static KeyBinding bind(String name, int code) {
        return KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.fpvdrone." + name, code, "key.categories.gameplay"));
    }

    private static float axis(KeyBinding plus, KeyBinding minus) {
        return (plus.isPressed() ? 1 : 0) - (minus.isPressed() ? 1 : 0);
    }

    private static void start(MinecraftClient client, DroneEntity d) {
        drone = d;
        while (client.options.attackKey.wasPressed()) {} // забываем старые нажатия
        DroneHud.reset(d);
        DroneTricks.reset();
        d.piloted = true;
        oldPerspective = client.options.getPerspective();
        client.options.setPerspective(Perspective.FIRST_PERSON);
        client.player.forwardSpeed = 0;
        client.player.sidewaysSpeed = 0;
        client.player.setJumping(false);
        client.setCameraEntity(d);
    }

    private static void stop(MinecraftClient client) {
        if (drone == null) return;
        if (drone.isRemoved()) DroneHud.lostSignal();
        drone.piloted = false;
        drone = null;
        client.options.setPerspective(oldPerspective);
        if (client.player != null) client.setCameraEntity(client.player);
    }
}
