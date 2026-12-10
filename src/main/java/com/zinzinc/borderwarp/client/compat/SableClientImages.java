package com.zinzinc.borderwarp.client.compat;

import com.zinzinc.borderwarp.BorderWarp;
import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.compat.SableCoordinates;
import com.zinzinc.borderwarp.compat.SableWorldAccess;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

/** A single continuous client image for every Sable pose, bounds and buffered sample. */
public final class SableClientImages {
    private static boolean bindingsFailed;

    private static boolean available() {
        if (bindingsFailed || !SableCoordinates.available()) return false;
        try {
            return Access.BUFFER != null;
        } catch (LinkageError | RuntimeException error) {
            bindingsFailed = true;
            BorderWarp.LOGGER.warn("Disabling BorderWarp Sable client pose integration", error);
            return false;
        }
    }

    public static Object snapshot(Object interpolator, Object pose) {
        var client = Minecraft.getInstance();
        if (client.level == null || client.player == null || Topology.bounds(client.level) == null || !available()) return pose;
        Object copy = SableWorldAccess.copyPose(pose);
        Vec3 reference = client.player.position();
        List<?> buffer = buffer(interpolator);
        synchronized (buffer) {
            if (!buffer.isEmpty()) {
                var last = SableWorldAccess.position(SableWorldAccess.call(Access.SNAPSHOT_POSE, buffer.getLast()));
                reference = new Vec3(last.x, last.y, last.z);
            }
        }
        project(copy, reference);
        return copy;
    }

    public static void align(Object sublevel) {
        var client = Minecraft.getInstance();
        if (client.level == null || client.player == null || Topology.bounds(client.level) == null || !available()) return;
        Object pose = SableWorldAccess.pose(sublevel);
        Vector3d pos = SableWorldAccess.position(pose);
        var image = Topology.nearest(client.level, new Vec3(pos.x, pos.y, pos.z), client.player.position());
        double dx = image.x - pos.x, dz = image.z - pos.z;
        if (dx == 0 && dz == 0) return;
        SableWorldAccess.position(pose).add(dx, 0, dz);
        SableWorldAccess.position(SableWorldAccess.lastPose(sublevel)).add(dx, 0, dz);
        Object interpolator = SableWorldAccess.call(Access.INTERPOLATOR, sublevel);
        SableWorldAccess.position(SableWorldAccess.call(Access.RUNNING, interpolator)).add(dx, 0, dz);
        List<?> buffer = buffer(interpolator);
        synchronized (buffer) {
            for (Object entry : buffer)
                SableWorldAccess.position(SableWorldAccess.call(Access.SNAPSHOT_POSE, entry)).add(dx, 0, dz);
        }
        try { Access.RENDER_PARTIAL.setFloat(sublevel, -1); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
        SableWorldAccess.call(Access.FORCE_BOUNDS, sublevel);
    }

    public static void project(Object pose, Vec3 reference) {
        var client = Minecraft.getInstance();
        if (client.level == null || !available()) return;
        var pos = SableWorldAccess.position(pose);
        var image = Topology.nearest(client.level, new Vec3(pos.x, pos.y, pos.z), reference);
        pos.set(image.x, image.y, image.z);
    }

    private static List<?> buffer(Object interpolator) {
        try { return (List<?>) Access.BUFFER.get(interpolator); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }

    private static final class Access {
        static final Method INTERPOLATOR, RUNNING, SNAPSHOT_POSE, FORCE_BOUNDS;
        static final Field BUFFER, RENDER_PARTIAL;
        static {
            try {
                var sublevel = Class.forName("dev.ryanhcode.sable.sublevel.ClientSubLevel");
                var interpolator = Class.forName("dev.ryanhcode.sable.network.client.SubLevelSnapshotInterpolator");
                INTERPOLATOR = sublevel.getMethod("getInterpolator");
                RUNNING = interpolator.getMethod("getInterpolatedPose");
                SNAPSHOT_POSE = Class.forName("dev.ryanhcode.sable.network.client.SubLevelSnapshotInterpolator$Snapshot").getMethod("pose");
                FORCE_BOUNDS = sublevel.getMethod("forceUpdateBounds");
                BUFFER = interpolator.getField("buffer");
                RENDER_PARTIAL = sublevel.getDeclaredField("lastRenderPosePartialTick");
                RENDER_PARTIAL.setAccessible(true);
            } catch (ReflectiveOperationException error) { throw new ExceptionInInitializerError(error); }
        }
    }
    private SableClientImages() {}
}
