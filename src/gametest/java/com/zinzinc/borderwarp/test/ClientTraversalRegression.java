package com.zinzinc.borderwarp.test;

import com.zinzinc.borderwarp.BorderWarp;
import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.client.ClientView;
import com.zinzinc.borderwarp.world.ViewOffset;
import com.zinzinc.borderwarp.world.WrapBounds;
import java.util.ArrayDeque;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Real held input across the whole minimum-size world, without position writes during a route. */
@EventBusSubscriber(modid = "borderwarp", value = Dist.CLIENT)
public final class ClientTraversalRegression {
    private static final int[][] DIRECTIONS = {{1,0}, {-1,0}, {0,1}, {0,-1}, {1,1}, {-1,-1}, {1,-1}, {-1,1}};
    private static int route = -1, ticks, settling, samples, totalSamples, completed;
    private static boolean moving, active;
    private static Vec3 start, previousPlayer, previousMob;
    private static Entity mobIdentity;
    private static ViewOffset startOffset;
    private static double maxMobStep;
    private static final ArrayDeque<String> TRACE = new ArrayDeque<>();

    public static boolean active() { return active; }

    public static void start() {
        active = true; route = 0; arrange();
    }

    private static float yaw() {
        int[] direction = DIRECTIONS[route];
        return (float)Math.toDegrees(Math.atan2(-direction[0], direction[1]));
    }

    @SubscribeEvent
    public static void input(ClientTickEvent.Pre event) {
        if (!active || !moving) return;
        var client = Minecraft.getInstance();
        if (client.player == null) return;
        // Apply before input simulation; render-frame mouse deltas must not bend a route.
        client.player.setYRot(yaw()); client.player.setXRot(0);
        client.options.keyLeft.setDown(false); client.options.keyRight.setDown(false);
        client.options.keyDown.setDown(false); client.options.keyJump.setDown(false);
        client.options.keyShift.setDown(false); client.options.keySprint.setDown(false);
    }

    private static void arrange() {
        ticks = 0; settling = 0; samples = 0; moving = false; previousMob = null; mobIdentity = null; TRACE.clear();
        var client = Minecraft.getInstance();
        client.options.keyUp.setDown(false);
        int[] direction = DIRECTIONS[route];
        float rotation = yaw();
        var id = client.player.getUUID();
        client.getSingleplayerServer().execute(() -> {
            var player = client.getSingleplayerServer().getPlayerList().getPlayer(id);
            player.stopRiding();
            player.getAbilities().flying = true;
            player.getAbilities().setFlyingSpeed(0.08F);
            player.onUpdateAbilities();
            // Only the initial placement uses teleport. The entire route uses normal input.
            player.teleportTo(player.serverLevel(), 0.5, 180, 0.5, rotation, 0);
            player.setDeltaMovement(Vec3.ZERO);
            WarpSmokeFixture.prepareTraversal(direction[0], direction[1]);
        });
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!active) return;
        var client = Minecraft.getInstance();
        if (client.player == null || client.level == null || client.screen != null) return;
        var bounds = Topology.bounds(client.level);
        if (!new WrapBounds(-128, 128, -128, 128).equals(bounds))
            throw new AssertionError("Traversal must use minimum half-size 128");
        if (++ticks > 1200) throw new AssertionError("Traversal timed out at route " + route);
        if (!moving) {
            client.options.keyUp.setDown(false);
            Entity nearby = client.level.getEntity(WarpSmokeFixture.walkerId);
            if (ticks < 40 || Math.abs(bounds.wrapX(client.player.getX()) - 0.5) > 1
                    || Math.abs(bounds.wrapZ(client.player.getZ()) - 0.5) > 1
                    || Math.abs(client.player.getY() - 180) > 0.1
                    || nearby == null || nearby.position().distanceTo(client.player.position()) > 16
                    || Math.abs(nearby.getY() - 180) > 0.1
                    || Math.abs(nearby.lerpTargetX() - nearby.getX()) > 1
                    || Math.abs(nearby.lerpTargetZ() - nearby.getZ()) > 1) return;
            start = previousPlayer = client.player.position();
            startOffset = ClientView.offset();
            moving = true; ticks = 0;
            BorderWarp.LOGGER.info("TRAVERSE START: route={}, direction=({}, {}), halfSize=128, start={}, distancePerAxis={}",
                    route, DIRECTIONS[route][0], DIRECTIONS[route][1], start, bounds.width() * 1.6);
        }
        int[] direction = DIRECTIONS[route];
        Vec3 position = client.player.position();
        if (position.distanceTo(previousPlayer) > 4)
            throw new AssertionError("Player jumped during straight traversal: " + previousPlayer + " -> " + position);
        previousPlayer = position;
        Vec3 displacement = position.subtract(start);
        if (Math.abs(displacement.y) > 0.5 || Math.abs(displacement.x * direction[1] - displacement.z * direction[0]) > 0.5)
            throw new AssertionError("Traversal left its straight line: " + displacement);
        checkMob(client, bounds);
        double progress = Math.max(displacement.x * direction[0], displacement.z * direction[1]);
        if (progress >= bounds.width() * 1.6 || settling > 0) {
            client.options.keyUp.setDown(false);
            if (++settling >= 25) finishRoute(client, bounds, displacement);
        } else {
            client.player.setYRot(yaw());
            client.player.setXRot(0);
            client.options.keyUp.setDown(true);
        }
    }

    private static void checkMob(Minecraft client, WrapBounds bounds) {
        Entity mob = client.level.getEntity(WarpSmokeFixture.walkerId);
        if (mob != null) {
            if (TRACE.size() == 20) TRACE.removeFirst();
            TRACE.addLast("player=" + client.player.position() + " mob=" + mob.position() + " tick=" + mob.tickCount
                    + " chunk=" + mob.chunkPosition() + " loaded=" + (client.level.getChunkSource().getChunk(mob.chunkPosition().x, mob.chunkPosition().z, false) != null)
                    + " target=" + mob.lerpTargetX() + "," + mob.lerpTargetZ());
            if (client.level.getChunkSource().getChunk(mob.chunkPosition().x, mob.chunkPosition().z, false) == null)
                throw new AssertionError("Traversal mob entered a missing display chunk: " + TRACE);
        }
        if (mob == null || mob.position().distanceTo(client.player.position()) > 24) {
            if (moving && ticks > 40) throw new AssertionError("Nearby traversal mob disappeared: player="
                    + client.player.position() + ", mob=" + (mob == null ? "missing" : mob.position())
                    + ", id=" + WarpSmokeFixture.walkerId + ", previous=" + previousMob);
            return;
        }
        if (previousMob != null) {
            double step = mob.position().distanceTo(previousMob);
            maxMobStep = Math.max(maxMobStep, step);
            if (mob != mobIdentity || step > 4 || Math.abs(mob.xOld - mob.getX()) > 4
                    || Math.abs(mob.zOld - mob.getZ()) > 4
                    || Math.abs(mob.lerpTargetX() - mob.getX()) > 12
                    || Math.abs(mob.lerpTargetZ() - mob.getZ()) > 12
                    || !bounds.contains(mob.getPositionCodec().getBase().x, mob.getPositionCodec().getBase().z))
                throw new AssertionError("Nearby mob lost continuous coordinates: " + previousMob + " -> " + mob.position()
                        + ", target=" + new Vec3(mob.lerpTargetX(), mob.lerpTargetY(), mob.lerpTargetZ())
                        + ", codec=" + mob.getPositionCodec().getBase() + ", trace=" + TRACE);
            samples++; totalSamples++;
        }
        previousMob = mob.position(); mobIdentity = mob;
    }

    private static void finishRoute(Minecraft client, WrapBounds bounds, Vec3 displacement) {
        var offset = ClientView.offset();
        int wrapsX = (offset.x() - startOffset.x()) / bounds.width();
        int wrapsZ = (offset.z() - startOffset.z()) / bounds.depth();
        int[] direction = DIRECTIONS[route];
        if (wrapsX != direction[0] * 2 || wrapsZ != direction[1] * 2 || samples < 100)
            throw new AssertionError("Traversal did not cross both successive boundaries: wraps=" + wrapsX + "," + wrapsZ + ", samples=" + samples);
        Vec3 expected = client.player.position();
        var playerId = client.player.getUUID();
        int finishedRoute = route;
        client.getSingleplayerServer().execute(() -> {
            var player = client.getSingleplayerServer().getPlayerList().getPlayer(playerId);
            if (!bounds.contains(player.getX(), player.getZ())
                    || Math.abs(bounds.deltaX(player.getX() - expected.x)) > 1
                    || Math.abs(bounds.deltaZ(player.getZ() - expected.z)) > 1)
                throw new AssertionError("Traversal server/client position mismatch: " + player.position() + " / " + expected);
            BorderWarp.LOGGER.info("TRAVERSE SERVER PASS: route={}, canonical={}", finishedRoute, player.position());
        });
        BorderWarp.LOGGER.info("TRAVERSE PASS: route={}, displacement={}, wraps=({}, {}), mobSamples={}, maxMobStep={}",
                route, displacement, wrapsX, wrapsZ, samples, maxMobStep);
        completed++;
        if (++route < DIRECTIONS.length) { arrange(); return; }
        client.options.keyUp.setDown(false);
        var id = client.player.getUUID();
        client.getSingleplayerServer().execute(() -> {
            WarpSmokeFixture.traversal = false;
            var player = client.getSingleplayerServer().getPlayerList().getPlayer(id);
            player.getAbilities().setFlyingSpeed(0.05F);
            player.onUpdateAbilities();
        });
        active = false;
        BorderWarp.LOGGER.info("TRAVERSE PASS: routes={}, mobSamples={}, maxMobStep={}, inputOnly=true, masterVolume=0",
                completed, totalSamples, maxMobStep);
        ClientSeamRegression.start();
    }
}
