package com.zinzinc.borderwarp.test;

import com.zinzinc.borderwarp.BorderWarp;
import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.client.ClientView;
import com.zinzinc.borderwarp.world.ViewOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Screenshot;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

/** Checks the entire subscribed view, including images far from the player. */
public final class ClientChunkLoadingRegression {
    private static final int[][] DIRECTIONS = {{1,0}, {-1,0}, {0,1}, {0,-1}, {1,1}, {-1,-1}, {1,-1}, {-1,1}};
    private static int phase, ticks, route, stable;
    private static boolean placed;
    private static Vec3 flightStart;
    private static ViewOffset flightOffset;
    private static final Map<String, Integer> MISSING_AGE = new HashMap<>();
    private static boolean movingSetup;
    private static int movingSamples;

    public static void tick(Minecraft client) {
        if (Topology.bounds(client.level) == null) return;
        if (Boolean.getBoolean("borderwarp.movingChunks") && !movingSetup) {
            movingSetup = true; route = DIRECTIONS.length * 2;
            client.options.renderDistance().set(6); client.options.broadcastOptions();
        }
        if (route >= DIRECTIONS.length * 2) { tickFlight(client); return; }
        client.options.keyUp.setDown(false);
        client.player.setDeltaMovement(Vec3.ZERO);
        if (!placed) {
            placed = true; ticks = 0; stable = 0;
            int radius = route < DIRECTIONS.length ? 4 : 12;
            client.options.renderDistance().set(radius);
            client.options.broadcastOptions();
            int[] direction = DIRECTIONS[route % DIRECTIONS.length];
            var id = client.player.getUUID();
            client.getSingleplayerServer().execute(() -> {
                var player = client.getSingleplayerServer().getPlayerList().getPlayer(id);
                player.getAbilities().flying = true;
                player.onUpdateAbilities();
                player.teleportTo(player.serverLevel(), direction[0] * 125.5, 180, direction[1] * 125.5, -90, 0);
            });
            return;
        }
        if (++ticks < 60) return;
        var center = client.player.chunkPosition();
        int radius = client.options.getEffectiveRenderDistance();
        var missing = missing(client);
        if (!missing.isEmpty()) {
            stable = 0;
            if (ticks % 100 == 0) BorderWarp.LOGGER.info("CHUNKS waiting: route={}, phase={}, radius={}, center={}, missing={}",
                    route, phase, radius, center, missing);
            if (ticks > 400) throw new AssertionError("Missing subscribed chunks: route=" + route + ", phase=" + phase
                    + ", offset=" + ClientView.offset() + ", center=" + center + ", missing=" + missing);
            return;
        }
        if (++stable < 10) return;
        BorderWarp.LOGGER.info("CHUNKS PASS: route={}, phase={}, radius={}, center={}, offset={}",
                route, phase, radius, center, ClientView.offset());
        if (phase == 0) {
            int[] direction = DIRECTIONS[route % DIRECTIONS.length];
            client.player.setPos(client.player.getX() + direction[0] * 3, 180, client.player.getZ() + direction[1] * 3);
            phase = 1; ticks = 0; stable = 0;
        } else {
            phase = 0; placed = false; route++;
        }
    }

    static java.util.List<String> missing(Minecraft client) {
        var missing = new ArrayList<String>();
        var center = client.player.chunkPosition();
        int radius = client.options.getEffectiveRenderDistance();
        for (int x = center.x - radius - 1; x <= center.x + radius + 1; x++)
            for (int z = center.z - radius - 1; z <= center.z + radius + 1; z++)
                if (ChunkTrackingView.isWithinDistance(center.x, center.z, radius, x, z, true)
                        && client.level.getChunkSource().getChunk(x, z, false) == null)
                    missing.add(x + "," + z);
        if (ModList.get().isLoaded("sodium")) {
            try {
                var holder = Class.forName("net.caffeinemc.mods.sodium.client.render.chunk.map.ChunkTrackerHolder");
                Object tracker = holder.getMethod("get", net.minecraft.client.multiplayer.ClientLevel.class).invoke(null, client.level);
                var ready = (it.unimi.dsi.fastutil.longs.LongCollection) tracker.getClass().getMethod("getReadyChunks").invoke(tracker);
                for (int x = center.x - radius + 1; x <= center.x + radius - 1; x++)
                    for (int z = center.z - radius + 1; z <= center.z + radius - 1; z++) {
                        boolean surrounded = true;
                        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
                            surrounded &= ChunkTrackingView.isWithinDistance(center.x, center.z, radius, x + dx, z + dz, true);
                        if (surrounded && !ready.contains(ChunkPos.asLong(x, z))) missing.add("render:" + x + "," + z);
                    }
            } catch (ReflectiveOperationException error) { throw new AssertionError("Cannot inspect Sodium chunk readiness", error); }
        }
        return missing;
    }

    private static void tickFlight(Minecraft client) {
        int direction = route == DIRECTIONS.length * 2 ? 1 : -1;
        float yaw = direction > 0 ? -45 : 135;
        if (!placed) {
            placed = true; ticks = 0; phase = 0;
            var id = client.player.getUUID();
            client.getSingleplayerServer().execute(() -> {
                var player = client.getSingleplayerServer().getPlayerList().getPlayer(id);
                player.getAbilities().flying = true;
                player.getAbilities().setFlyingSpeed(0.08F);
                player.onUpdateAbilities();
                player.teleportTo(player.serverLevel(), 0.5, 150, 0.5, yaw, 60);
            });
            return;
        }
        ticks++;
        if (phase == 0) {
            if (ticks < 80 || !missing(client).isEmpty()) {
                if (ticks > 400) throw new AssertionError("Flight setup missing chunks");
                return;
            }
            flightStart = client.player.position(); flightOffset = ClientView.offset(); phase = 1; ticks = 0;
        }
        client.player.setYRot(yaw); client.player.setXRot(60);
        var delta = client.player.position().subtract(flightStart);
        if (phase == 1 && Math.min(delta.x * direction, delta.z * direction) < 409.6) {
            var nearbyMissing = missing(client).stream().filter(key -> {
                String[] coordinates = key.replace("render:", "").split(",");
                var center = client.player.chunkPosition();
                return Math.abs(Integer.parseInt(coordinates[0]) - center.x) <= 2
                        && Math.abs(Integer.parseInt(coordinates[1]) - center.z) <= 2;
            }).toList();
            MISSING_AGE.keySet().retainAll(nearbyMissing);
            for (String key : nearbyMissing) {
                int age = MISSING_AGE.merge(key, 1, Integer::sum);
                if (age > 10) throw new AssertionError("Nearby chunk lost while moving: " + key + ", age=" + age
                        + ", player=" + client.player.position() + ", offset=" + ClientView.offset());
            }
            movingSamples++;
            if (ticks % 100 == 0) {
                BorderWarp.LOGGER.info("MOVING CHUNKS sample: player={}, offset={}, missing={}", client.player.position(), ClientView.offset(), nearbyMissing);
                Screenshot.grab(client.gameDirectory, "moving-chunks-" + direction + "-" + ticks + ".png", client.getMainRenderTarget(), message -> {});
            }
            client.options.keyUp.setDown(true);
            if (ticks > 1000) throw new AssertionError("Flight did not complete: " + delta);
            return;
        }
        client.options.keyUp.setDown(false);
        if (phase == 1) { phase = 2; ticks = 0; }
        if (ticks < 60) return;
        var missing = missing(client);
        if (!missing.isEmpty()) {
            if (ticks > 400) throw new AssertionError("Missing chunks after held-input flight: " + missing);
            return;
        }
        var offset = ClientView.offset();
        if (offset.x() - flightOffset.x() != direction * 512 || offset.z() - flightOffset.z() != direction * 512)
            throw new AssertionError("Flight must cross two successive boundaries on both axes");
        BorderWarp.LOGGER.info("CHUNKS FLIGHT PASS: direction={}, displacement={}, offset={}, inputOnly=true", direction, delta, offset);
        if (++route == DIRECTIONS.length * 2 + 2) {
            BorderWarp.LOGGER.info("CHUNKS COMPLETE PASS: fullViews={}, heldInputFlights=2, movingSamples={}",
                    Boolean.getBoolean("borderwarp.movingChunks") ? 0 : 32, movingSamples);
            client.stop();
        } else placed = false;
    }

    private ClientChunkLoadingRegression() {}
}
