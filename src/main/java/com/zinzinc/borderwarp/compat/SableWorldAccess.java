package com.zinzinc.borderwarp.compat;

import com.zinzinc.borderwarp.BorderWarp;
import com.zinzinc.borderwarp.Topology;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.IdentityHashMap;
import net.minecraft.world.level.Level;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Optional Sable 2.0.6 world-pose bridge. Plot coordinates and rotation points never move. */
public final class SableWorldAccess {
    private static boolean staffUnavailable;

    public static boolean hasBindings() { return Access.READ_POSE != null; }

    public static Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName(name, false, SableWorldAccess.class.getClassLoader());
    }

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
        if (!SableCoordinates.available()) return;
        var level = level(sublevel);
        var bounds = Topology.bounds(level);
        if (bounds == null) return;
        Object pose = pose(sublevel);
        Vector3d pos = position(pose);
        if (!Double.isFinite(pos.x) || !Double.isFinite(pos.z) || bounds.contains(pos.x, pos.z)) return;
        Object pipeline = call(Access.PIPELINE, physics);
        if (!(pipeline instanceof SableConstraints.Pipeline tracked)) return;
        var component = tracked.borderwarp$constraints().movableComponent(sublevel);
        if (component.isEmpty()) return;

        // A stable reference keeps a member straddling the seam from undoing the group's wrap.
        int runtimeId = (int) call(Access.RUNTIME_ID, sublevel);
        for (Object member : component) {
            if ((boolean) call(Access.REMOVED, member) || (int) call(Access.RUNTIME_ID, member) < runtimeId) return;
        }
        double dx = bounds.wrapX(pos.x) - pos.x, dz = bounds.wrapZ(pos.z) - pos.z;
        if (component.size() == 1) {
            translate(pipeline, sublevel, pose, dx, dz);
            return;
        }

        // updatePose is called one body at a time. Read every member's current native pose
        // before moving any body so earlier and later updatePose calls see the same shift.
        var poses = new IdentityHashMap<Object, Object>();
        for (Object member : component) {
            Object nativePose = member == sublevel ? pose : copyPose(pose(member));
            if (member != sublevel) call(Access.READ_POSE, pipeline, member, nativePose);
            if (!position(nativePose).isFinite() || !((Quaterniondc) call(Access.ORIENTATION, nativePose)).isFinite()) return;
            poses.put(member, nativePose);
        }
        poses.forEach((member, nativePose) -> translate(pipeline, member, nativePose, dx, dz));
    }

    private static void translate(Object pipeline, Object sublevel, Object pose, double dx, double dz) {
        var pos = position(pose);
        var target = new Vector3d(pos).add(dx, 0, dz);
        // Rapier teleport changes the pose while retaining linear/angular velocities.
        call(Access.TELEPORT, pipeline, sublevel, target, call(Access.ORIENTATION, pose));
        position(lastPose(sublevel)).add(dx, 0, dz);
        updateBounds(sublevel);
        call(Access.FORCE_GLOBAL_BOUNDS, sublevel);
    }

    public static void trackConstraint(SableConstraints constraints, Object a, Object b, Object config, Object handle) {
        if (!SableCoordinates.available() || !(handle instanceof SableConstraints.Handle tracked)) return;
        boolean aIsSublevel = Access.SERVER_SUBLEVEL.isInstance(a), bIsSublevel = Access.SERVER_SUBLEVEL.isInstance(b);
        if (aIsSublevel && bIsSublevel) {
            constraints.add(a, b, tracked);
        } else if (aIsSublevel || bIsSublevel) {
            // Free world joints can follow their moving target (e.g. the physics staff).
            if ((a == null || b == null) && Access.FREE_CONSTRAINT.isInstance(config)) return;
            constraints.add(aIsSublevel ? a : b, null, tracked);
        }
    }

    public static Vector3d staffGoal(Object session, Vector3d goal) {
        if (!SableCoordinates.available() || staffUnavailable) return goal;
        Object sublevel;
        try { sublevel = StaffAccess.SUBLEVEL.get(session); }
        catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            staffUnavailable = true;
            BorderWarp.LOGGER.warn("Disabling BorderWarp physics-staff integration", error);
            return goal;
        }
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
        static final Method READ_POSE, RUNTIME_ID, REMOVED;
        static final Class<?> SERVER_SUBLEVEL, FREE_CONSTRAINT;
        static final Constructor<?> COPY;
        static final MethodHandle CONTAINER;
        static {
            try {
                var sublevel = type("dev.ryanhcode.sable.sublevel.SubLevel");
                var pose = type("dev.ryanhcode.sable.companion.math.Pose3dc");
                var mutablePose = type("dev.ryanhcode.sable.companion.math.Pose3d");
                var container = type("dev.ryanhcode.sable.api.sublevel.SubLevelContainer");
                // Reflecting all getContainer overloads would resolve ClientLevel on a dedicated server.
                CONTAINER = MethodHandles.publicLookup().findStatic(container, "getContainer", MethodType.methodType(container, Level.class))
                        .asType(MethodType.methodType(Object.class, Level.class));
                LEVEL = sublevel.getMethod("getLevel");
                POSE = sublevel.getMethod("logicalPose");
                LAST_POSE = sublevel.getMethod("lastPose");
                POSITION = pose.getMethod("position");
                ORIENTATION = pose.getMethod("orientation");
                COPY = mutablePose.getConstructor(pose);
                UPDATE_BOUNDS = sublevel.getMethod("updateBoundingBox");
                FORCE_GLOBAL_BOUNDS = sublevel.getMethod("forceUpdateGlobalBounds");
                PIPELINE = type("dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem").getMethod("getPipeline");
                var pipeline = type("dev.ryanhcode.sable.api.physics.PhysicsPipeline");
                TELEPORT = pipeline.getMethod("teleport",
                        type("dev.ryanhcode.sable.api.physics.PhysicsPipelineBody"), Vector3dc.class, Quaterniondc.class);
                SERVER_SUBLEVEL = type("dev.ryanhcode.sable.sublevel.ServerSubLevel");
                FREE_CONSTRAINT = type("dev.ryanhcode.sable.api.physics.constraint.FreeConstraintConfiguration");
                READ_POSE = pipeline.getMethod("readPose", SERVER_SUBLEVEL, mutablePose);
                RUNTIME_ID = SERVER_SUBLEVEL.getMethod("getRuntimeId");
                REMOVED = sublevel.getMethod("isRemoved");
            } catch (ReflectiveOperationException error) { throw new ExceptionInInitializerError(error); }
        }
    }
    private static final class StaffAccess {
        static final Field SUBLEVEL;
        static {
            try {
                SUBLEVEL = type("dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler$DragSession").getDeclaredField("subLevel");
                SUBLEVEL.setAccessible(true);
            } catch (ReflectiveOperationException error) { throw new ExceptionInInitializerError(error); }
        }
    }
    private SableWorldAccess() {}
}
