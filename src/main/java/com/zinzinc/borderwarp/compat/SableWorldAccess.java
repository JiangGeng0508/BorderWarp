package com.zinzinc.borderwarp.compat;

import com.zinzinc.borderwarp.Topology;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.world.level.Level;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Optional Sable 2.0.6 world-pose bridge. Plot coordinates and rotation points never move. */
public final class SableWorldAccess {
    public static Object container(Level level) {
        try { return (Object) Access.CONTAINER.invokeExact(level); }
        catch (Throwable error) { throw new IllegalStateException(error); }
    }
    public static Level level(Object sublevel) { return (Level) call(Access.LEVEL, sublevel); }
    public static Object pose(Object sublevel) { return call(Access.POSE, sublevel); }
    public static Object lastPose(Object sublevel) { return call(Access.LAST_POSE, sublevel); }
    public static Vector3d position(Object pose) { return (Vector3d) call(Access.POSITION, pose); }
    public static Object copyPose(Object pose) {
        try { return Access.COPY.newInstance(pose); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }
    public static void updateBounds(Object sublevel) { call(Access.UPDATE_BOUNDS, sublevel); }

    public static void wrapPhysics(Object physics, Object sublevel) {
        var level = level(sublevel);
        var bounds = Topology.bounds(level);
        if (bounds == null) return;
        Object pose = pose(sublevel);
        Vector3d pos = position(pose);
        if (!Double.isFinite(pos.x) || !Double.isFinite(pos.z) || bounds.contains(pos.x, pos.z)) return;
        double dx = bounds.wrapX(pos.x) - pos.x, dz = bounds.wrapZ(pos.z) - pos.z;
        var target = new Vector3d(pos).add(dx, 0, dz);
        // Rapier teleport changes the pose while retaining linear/angular velocities.
        call(Access.TELEPORT, call(Access.PIPELINE, physics), sublevel, target, call(Access.ORIENTATION, pose));
        position(lastPose(sublevel)).add(dx, 0, dz);
        updateBounds(sublevel);
        call(Access.FORCE_GLOBAL_BOUNDS, sublevel);
    }

    public static Vector3d staffGoal(Object session, Vector3d goal) {
        Object sublevel;
        try { sublevel = StaffAccess.SUBLEVEL.get(session); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
        var reference = position(pose(sublevel));
        var bounds = Topology.bounds(level(sublevel));
        if (bounds != null) goal.set(bounds.nearestX(goal.x, reference.x), goal.y, bounds.nearestZ(goal.z, reference.z));
        return goal;
    }

    public static Object call(Method method, Object receiver, Object... args) {
        try { return method.invoke(receiver, args); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException("BorderWarp Sable world-pose bridge failed: " + method, error); }
    }

    private static final class Access {
        static final Method LEVEL, POSE, LAST_POSE, POSITION, ORIENTATION, UPDATE_BOUNDS, FORCE_GLOBAL_BOUNDS, PIPELINE, TELEPORT;
        static final Constructor<?> COPY;
        static final MethodHandle CONTAINER;
        static {
            try {
                var sublevel = Class.forName("dev.ryanhcode.sable.sublevel.SubLevel");
                var pose = Class.forName("dev.ryanhcode.sable.companion.math.Pose3dc");
                var container = Class.forName("dev.ryanhcode.sable.api.sublevel.SubLevelContainer");
                // Reflecting all getContainer overloads would resolve ClientLevel on a dedicated server.
                CONTAINER = MethodHandles.publicLookup().findStatic(container, "getContainer", MethodType.methodType(container, Level.class))
                        .asType(MethodType.methodType(Object.class, Level.class));
                LEVEL = sublevel.getMethod("getLevel");
                POSE = sublevel.getMethod("logicalPose");
                LAST_POSE = sublevel.getMethod("lastPose");
                POSITION = pose.getMethod("position");
                ORIENTATION = pose.getMethod("orientation");
                COPY = Class.forName("dev.ryanhcode.sable.companion.math.Pose3d").getConstructor(pose);
                UPDATE_BOUNDS = sublevel.getMethod("updateBoundingBox");
                FORCE_GLOBAL_BOUNDS = sublevel.getMethod("forceUpdateGlobalBounds");
                PIPELINE = Class.forName("dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem").getMethod("getPipeline");
                TELEPORT = Class.forName("dev.ryanhcode.sable.api.physics.PhysicsPipeline").getMethod("teleport",
                        Class.forName("dev.ryanhcode.sable.api.physics.PhysicsPipelineBody"), Vector3dc.class, org.joml.Quaterniondc.class);
            } catch (ReflectiveOperationException error) { throw new ExceptionInInitializerError(error); }
        }
    }
    private static final class StaffAccess {
        static final Field SUBLEVEL;
        static {
            try {
                SUBLEVEL = Class.forName("dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler$DragSession").getDeclaredField("subLevel");
                SUBLEVEL.setAccessible(true);
            } catch (ReflectiveOperationException error) { throw new ExceptionInInitializerError(error); }
        }
    }
    private SableWorldAccess() {}
}
