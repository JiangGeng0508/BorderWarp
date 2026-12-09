package com.zinzinc.borderwarp.test;

import com.zinzinc.borderwarp.BorderWarp;
import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.client.compat.SableClientImages;
import com.zinzinc.borderwarp.compat.SableWorldAccess;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Actual assembly outside the seam, continuous pose samples and native physics-staff constraints. */
public final class SableSeamSmoke {
    private static final double[] DRAG_TARGETS = {130.5, 122, 137, 122, 136};
    private static final int TICKS_PER_TARGET = 50;
    private static final BlockPos PLAYER_FLOOR = new BlockPos(116, 180, 0);
    private record Fixture(UUID id, BlockPos plot, Object body, Object physics, Object staff, ServerPlayer player, Item staffItem) {}
    private static CompletableFuture<Fixture> fixture;
    private static CompletableFuture<Vector3d> action;
    private static int ticks, readyTicks, dragTicks;
    private static boolean done;
    private static Object trackedBody;
    private static Vector3d previous;

    public static void tick(Minecraft client) {
        if (done || Topology.bounds(client.level) == null) return;
        try {
            if (fixture == null) {
                var server = client.getSingleplayerServer();
                UUID playerId = client.player.getUUID();
                fixture = server.submit(() -> {
                    try {
                        var player = server.getPlayerList().getPlayer(playerId);
                        var level = player.serverLevel();
                        level.setBlock(PLAYER_FLOOR, Blocks.STONE.defaultBlockState(), 3);
                        player.teleportTo(level, PLAYER_FLOOR.getX() + 0.5, PLAYER_FLOOR.getY() + 1,
                                PLAYER_FLOOR.getZ() + 0.5, -90, 10);
                        var source = new BlockPos(130, 180, 0);
                        level.setBlock(source, Blocks.GOLD_BLOCK.defaultBlockState(), 3);
                        level.setBlock(source.east(), Blocks.CHEST.defaultBlockState(), 3);
                        var assembly = SableAssemblyTests.assemble(level, source, List.of(source, source.east()));
                        if (!level.getBlockState(assembly.destination()).is(Blocks.GOLD_BLOCK))
                            throw new AssertionError("Outside assembly lost plot block " + assembly.destination());
                        Object container = container(level);
                        Object physics = invoke(container, "physicsSystem");
                        // Hold the body until its first client image and interpolation checks finish.
                        physics.getClass().getMethod("setPaused", boolean.class).invoke(physics, true);
                        Object staff = Class.forName("dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler")
                                .getMethod("get", net.minecraft.server.level.ServerLevel.class).invoke(null, level);
                        Item staffItem = BuiltInRegistries.ITEM.get(ResourceLocation.parse("simulated:creative_physics_staff"));
                        var stack = new ItemStack(staffItem);
                        if (stack.isEmpty()) throw new AssertionError("Simulated physics staff item is missing");
                        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                        return new Fixture((UUID) invoke(assembly.sublevel(), "getUniqueId"), assembly.destination(),
                                assembly.sublevel(), physics, staff, player, staffItem);
                    } catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
                });
            }
            ticks++;
            if (!fixture.isDone()) {
                if (ticks > 1000) throw new AssertionError("Timed out assembling the Sable fixture on the server");
                return;
            }
            Fixture f = fixture.join();
            Object c = container(client.level);
            Object body = c.getClass().getMethod("getSubLevel", UUID.class).invoke(c, f.id());
            Vector3d serverPos = null;
            if (action != null && action.isDone()) serverPos = action.join();
            if (trackedBody != null && body != trackedBody)
                throw new AssertionError("Client lost the tracked Sable body during drag at step " + dragTicks);
            var plotState = client.level.getBlockState(f.plot());
            if (ticks > 1000) throw new AssertionError("Sable seam smoke stalled at step " + dragTicks
                    + ", player " + client.player.position() + ", held item " + client.player.getMainHandItem()
                    + ", tracked body " + body + ", plot block " + plotState);
            if (body == null || !plotState.is(Blocks.GOLD_BLOCK) || !client.player.getMainHandItem().is(f.staffItem())
                    || client.player.distanceToSqr(PLAYER_FLOOR.getX() + 0.5, PLAYER_FLOOR.getY() + 1,
                            PLAYER_FLOOR.getZ() + 0.5) > 0.1) {
                readyTicks = 0;
                return;
            }
            if (trackedBody == null) {
                if (++readyTicks < 40) return;
                checkImages(client, body);
                trackedBody = body;
                ticks = 0;
                Screenshot.grab(client.gameDirectory, "sable-outside-seam.png", client.getMainRenderTarget(), message -> {});
                BorderWarp.LOGGER.info("SABLE SEAM IMAGES PASS: assembly at X=130, all four sides/corners, 3 image periods, buffered interpolation and render bounds");
            }
            if (action != null && serverPos == null) return;
            // Bound the wait for each server action. A slow integrated server may
            // take several client ticks to process every step along the route.
            ticks = 0;
            int leg = dragTicks / TICKS_PER_TARGET;
            if (leg < DRAG_TARGETS.length) {
                // Grab at the block center, then sweep the goal through the seam in both directions.
                double end = DRAG_TARGETS[leg];
                double start = DRAG_TARGETS[Math.max(0, leg - 1)];
                double target = Mth.lerp(Math.min(1.0, (dragTicks % TICKS_PER_TARGET) / 20.0), start, end);
                int step = ++dragTicks;
                action = client.getSingleplayerServer().submit(() -> {
                    try {
                        var pos = new Vector3d(SableWorldAccess.position(SableWorldAccess.pose(f.body())));
                        if ((boolean) invoke(f.body(), "isRemoved"))
                            throw new AssertionError("Server unloaded the Sable body during drag at " + pos);
                        if (Math.abs(pos.y - 180.5) > 15) throw new AssertionError("Dragging launched/dropped body: " + pos);
                        f.physics().getClass().getMethod("setPaused", boolean.class).invoke(f.physics(), false);
                        Vector3d relative = new Vector3d(target - f.player().getX(), 180.5 - f.player().getEyeY(), 0.5 - f.player().getZ());
                        Vector3d local = new Vector3d(f.plot().getX() + 0.5, f.plot().getY() + 0.5, f.plot().getZ() + 0.5);
                        f.staff().getClass().getMethod("drag", UUID.class, UUID.class, Vector3dc.class, Vector3dc.class, Quaterniondc.class)
                                .invoke(f.staff(), f.player().getUUID(), f.id(), relative, local, new Quaterniond());
                        return pos;
                    } catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
                });
                var pos = new Vector3d(SableWorldAccess.position(SableWorldAccess.pose(body)));
                if (previous != null && pos.distance(previous) > 12)
                    throw new AssertionError("Staff drag jumped in client image at step " + step + ": " + previous + " -> " + pos + ", server " + serverPos);
                if (pos.x < 110 || pos.x > 150) throw new AssertionError("Staff drag escaped nearby image: " + pos);
                previous = pos;
                if (step % TICKS_PER_TARGET == 0) {
                    double tolerance = 4;
                    if (Math.abs(pos.x - end) > tolerance) throw new AssertionError("Staff never reached drag target " + end + ": " + pos);
                    double expectedServerX = Topology.bounds(client.level).wrapX(end);
                    if (serverPos == null || Math.abs(serverPos.x - expectedServerX) > tolerance)
                        throw new AssertionError("Server body missed canonical drag target " + expectedServerX + ": " + serverPos);
                    BorderWarp.LOGGER.info("SABLE SEAM TARGET PASS step={} client={} server={}", step, pos, serverPos);
                    Screenshot.grab(client.gameDirectory, "sable-drag-seam-" + dragTicks + ".png", client.getMainRenderTarget(), message -> {});
                }
                return;
            }
            BorderWarp.LOGGER.info("SABLE SEAM COMPLETE PASS: actual staff constraint crossed +128 in both directions, same client/server sublevel identity");
            done = true; client.stop();
        } catch (Throwable error) {
            done = true; BorderWarp.LOGGER.error("SABLE SEAM FAIL", error); client.stop();
        }
    }

    private static void checkImages(Minecraft client, Object body) throws ReflectiveOperationException {
        var savedPlayer = client.player.position();
        Object saved = SableWorldAccess.copyPose(SableWorldAccess.pose(body));
        var poseType = Class.forName("dev.ryanhcode.sable.companion.math.Pose3dc");
        Object interpolator = invoke(body, "getInterpolator");
        var receive = interpolator.getClass().getMethod("receiveSnapshot", int.class, poseType);
        var sample = interpolator.getClass().getMethod("getSampleAt", double.class, Class.forName("dev.ryanhcode.sable.companion.math.Pose3d"));
        var buffer = (List<?>) interpolator.getClass().getField("buffer").get(interpolator);
        var renderPose = body.getClass().getMethod("renderPose", float.class);
        var partial = body.getClass().getDeclaredField("lastRenderPosePartialTick");
        partial.setAccessible(true);
        var contains = Class.forName("dev.ryanhcode.sable.companion.math.BoundingBox3dc")
                .getMethod("contains", double.class, double.class, double.class);
        int sampleTick = 10000;
        try {
            for (int period : new int[]{0, 1, -2}) for (int[] route : new int[][]{{1,0},{-1,0},{0,1},{0,-1},{1,1},{1,-1},{-1,1},{-1,-1}}) {
                double px = route[0] * 125 + period * 256, pz = route[1] * 125 - period * 256;
                client.player.setPos(px, 181, pz);
                Object a = SableWorldAccess.copyPose(saved), b = SableWorldAccess.copyPose(saved);
                SableWorldAccess.position(a).set(route[0] * 127, 180.5, route[1] * 127);
                SableWorldAccess.position(b).set(route[0] == 0 ? 0 : -route[0] * 127, 180.5, route[1] == 0 ? 0 : -route[1] * 127);
                var wire = new Vector3d(SableWorldAccess.position(b));
                buffer.clear();
                receive.invoke(interpolator, sampleTick, a); receive.invoke(interpolator, sampleTick + 2, b);
                Object mid = SableWorldAccess.copyPose(saved); sample.invoke(interpolator, sampleTick + 1.0, mid);
                var middle = SableWorldAccess.position(mid);
                double expectedX = route[0] * 128 + period * 256, expectedZ = route[1] * 128 - period * 256;
                if (Math.abs(middle.x - expectedX) > 0.01 || Math.abs(middle.z - expectedZ) > 0.01)
                    throw new AssertionError("Seam interpolation crossed the world interior: " + middle + " expected " + expectedX + "," + expectedZ);
                if (!SableWorldAccess.position(b).equals(wire)) throw new AssertionError("Shared network snapshot mutated");
                SableWorldAccess.position(SableWorldAccess.pose(body)).set(middle);
                SableWorldAccess.position(SableWorldAccess.lastPose(body)).set(middle);
                client.player.setPos(px + 256, 181, pz - 256);
                SableClientImages.align(body);
                var expected = new Vector3d(middle).add(256, 0, -256);
                Object render = renderPose.invoke(body, 0.5f);
                if (SableWorldAccess.position(render).distance(expected) > 0.01)
                    throw new AssertionError("Render history disagrees with visible image");
                if (!(boolean) contains.invoke(invoke(body, "boundingBox"), expected.x, expected.y, expected.z))
                    throw new AssertionError("Swept bounds did not follow the visible image");
                sample.invoke(interpolator, sampleTick + 1.0, mid);
                if (middle.distance(expected) > 0.01) throw new AssertionError("Buffered poses did not follow the visible image");
                sampleTick += 3;
            }
        } finally {
            client.player.setPos(savedPlayer);
            buffer.clear();
            SableWorldAccess.position(SableWorldAccess.pose(body)).set(SableWorldAccess.position(saved));
            SableWorldAccess.position(SableWorldAccess.lastPose(body)).set(SableWorldAccess.position(saved));
            interpolator.getClass().getMethod("setFirstPoses", poseType, poseType).invoke(interpolator, saved, saved);
            SableClientImages.align(body);
            invoke(body, "forceUpdateBounds");
            partial.setFloat(body, -1);
        }
    }
    private static Object container(Level level) throws ReflectiveOperationException {
        return SableWorldAccess.container(level);
    }
    private static Object invoke(Object receiver, String name) throws ReflectiveOperationException { return receiver.getClass().getMethod(name).invoke(receiver); }
}
