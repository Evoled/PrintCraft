package com.evoled.printcraft.compat.veil;

import com.evoled.printcraft.PrintCraft;
import com.evoled.printcraft.common.ModContent;
import com.evoled.printcraft.compat.iris.PhoneLight;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.light.data.PointLightData;
import foundry.veil.api.client.render.light.data.SpotLightData;
import foundry.veil.api.client.render.light.renderer.LightRenderHandle;
import foundry.veil.api.client.render.light.renderer.LightRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Real dynamic lights for the PrintCraft Phone through Veil (and, with an Iris shader pack, VILC):
 * the flashlight is a spot light that shines where the player looks, and the screen casts a small
 * blue glow back onto the player's hand and face. Client only, render thread only; only loaded when
 * Veil is installed, so nothing here is touched without it.
 */
public final class VeilPhoneLights {
    /** How far away other players' phones still get lights. */
    private static final double RANGE = 96;
    private static final Map<UUID, LightRenderHandle<SpotLightData>> BEAMS = new HashMap<>();
    private static final Map<UUID, LightRenderHandle<PointLightData>> GLOWS = new HashMap<>();
    private static boolean broken;

    private VeilPhoneLights() {
    }

    /** Called once from the client entry point when Veil is installed. */
    public static void register() {
        // the beam now does the directional lighting, so the all-round shader hand light is toned down
        PhoneLight.directionalBeam = true;
        net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents.START.register(
                context -> update(context.tickCounter().getGameTimeDeltaPartialTick(false)));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
                (handler, client) -> client.execute(VeilPhoneLights::clear));
        PrintCraft.LOGGER.info("Veil found - the PrintCraft Phone flashlight casts a real beam");
    }

    private static void update(float partialTick) {
        if (broken) {
            return;
        }
        try {
            updateLights(partialTick);
        } catch (Throwable t) {
            // a Veil change we don't know about: switch our lights off rather than break rendering
            broken = true;
            PrintCraft.LOGGER.warn("PrintCraft: Veil lights turned off after an error", t);
            clear();
        }
    }

    private static void updateLights(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            clear();
            return;
        }
        LightRenderer renderer = VeilRenderSystem.renderer().getLightRenderer();
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        Set<UUID> seen = new HashSet<>();
        for (AbstractClientPlayer player : mc.level.players()) {
            if (player.isSpectator() || player.distanceToSqr(camera) > RANGE * RANGE) {
                continue;
            }
            ItemStack main = player.getMainHandItem();
            boolean phone = main.is(ModContent.PRINT_PHONE) || player.getOffhandItem().is(ModContent.PRINT_PHONE);
            // the UV flashlight shines from either hand
            ItemStack uvStack = main.is(ModContent.UV_FLASHLIGHT) ? main
                    : player.getOffhandItem().is(ModContent.UV_FLASHLIGHT) ? player.getOffhandItem() : ItemStack.EMPTY;
            boolean uv = !uvStack.isEmpty() && uvStack.getOrDefault(ModContent.FLASHLIGHT, false);
            if (!phone && !uv) {
                continue;
            }
            UUID id = player.getUUID();
            seen.add(id);
            boolean flash = uv || (main.is(ModContent.PRINT_PHONE) && main.getOrDefault(ModContent.FLASHLIGHT, false));

            Vec3 eye = player.getEyePosition(partialTick);
            Vec3 look = player.getViewVector(partialTick);
            Vec3 right = look.cross(new Vec3(0, 1, 0));
            right = right.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : right.normalize();
            double side = player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
            // where the phone is held: in front of the chest, a little to the main-hand side
            Vec3 hand = eye.add(look.scale(0.45)).add(right.scale(0.28 * side)).add(0, -0.3, 0);

            if (flash) {
                LightRenderHandle<SpotLightData> beam = BEAMS.get(id);
                if (beam == null || !beam.isValid()) {
                    SpotLightData data = new SpotLightData();
                    data.setOcclusionEnabled(true);
                    beam = renderer.addLight(data);
                    BEAMS.put(id, beam);
                }
                SpotLightData data = beam.getLightData();
                if (uv) {
                    // blacklight: narrower, violet, dimmer to the eye
                    data.setAngle((float) Math.toRadians(16));
                    data.setDistance((float) com.evoled.printcraft.common.item.UvFlashlightItem.RANGE);
                    data.setColor(0.55F, 0.25F, 1.0F);
                    data.setBrightness(1.1F);
                } else {
                    data.setAngle((float) Math.toRadians(24));
                    data.setDistance(28.0F);
                    data.setColor(1.0F, 0.96F, 0.88F);
                    data.setBrightness(1.6F);
                }
                // In first person the beam starts at your eyes: a light from beside the camera shows the
                // shadow of everything it hits, which looks wrong on screen. Everyone else (and you in
                // third person) sees it come out of the phone.
                boolean firstPerson = player == mc.player && mc.options.getCameraType().isFirstPerson();
                Vec3 origin = firstPerson ? eye.add(look.scale(0.15)) : hand;
                data.getPositionMutable().set(origin.x, origin.y, origin.z);
                // the same way Veil aims a light from the camera: along the view direction
                boolean vertical = Math.abs(look.y) > 0.98;
                data.getOrientationMutable().identity().lookAlong((float) -look.x, (float) -look.y, (float) -look.z,
                        0, vertical ? 0 : 1, vertical ? 1 : 0);
                beam.markDirty();
                free(GLOWS.remove(id));
            } else if (phone) {
                free(BEAMS.remove(id));
                LightRenderHandle<PointLightData> glow = GLOWS.get(id);
                if (glow == null || !glow.isValid()) {
                    PointLightData data = new PointLightData();
                    data.setRadius(2.5F);
                    data.setBrightness(0.45F);
                    glow = renderer.addLight(data);
                    GLOWS.put(id, glow);
                }
                ItemStack held = main.is(ModContent.PRINT_PHONE) ? main : player.getOffhandItem();
                boolean paired = held.get(ModContent.PAIRED_PRINTER) != null;
                PointLightData data = glow.getLightData();
                data.setColor(paired ? 0.55F : 0.8F, paired ? 0.82F : 0.88F, 1.0F);
                // the screen faces the player, so the glow sits just in front of it, towards the face
                Vec3 screen = hand.add(look.scale(-0.12));
                data.setPosition(screen.x, screen.y, screen.z);
                glow.markDirty();
            } else {
                free(BEAMS.remove(id));
                free(GLOWS.remove(id));
            }
        }
        prune(BEAMS, seen);
        prune(GLOWS, seen);
    }

    private static <T extends LightRenderHandle<?>> void prune(Map<UUID, T> lights, Set<UUID> keep) {
        for (Iterator<Map.Entry<UUID, T>> it = lights.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, T> e = it.next();
            if (!keep.contains(e.getKey())) {
                free(e.getValue());
                it.remove();
            }
        }
    }

    private static void free(LightRenderHandle<?> handle) {
        if (handle != null && handle.isValid()) {
            handle.free();
        }
    }

    private static void clear() {
        BEAMS.values().forEach(VeilPhoneLights::free);
        GLOWS.values().forEach(VeilPhoneLights::free);
        BEAMS.clear();
        GLOWS.clear();
    }
}
