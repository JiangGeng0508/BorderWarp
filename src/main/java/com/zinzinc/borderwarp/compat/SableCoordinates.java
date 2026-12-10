package com.zinzinc.borderwarp.compat;

import com.zinzinc.borderwarp.BorderWarp;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/** Sable plots share the parent Level but use a separate, reserved chunk address space. */
public final class SableCoordinates {
    private static boolean available;
    private static boolean canWrapWorld = true;

    public static void install() {
        String version = OptionalMod.SABLE.installedVersion();
        if (version == null) return;
        canWrapWorld = false;
        if (!OptionalMod.SABLE.supports(version)) return;
        try {
            available = Access.CONTAINER != null && SableWorldAccess.hasBindings();
            canWrapWorld = available;
        } catch (LinkageError | RuntimeException error) {
            BorderWarp.LOGGER.warn("Could not bind BorderWarp Sable integration", error);
        }
    }

    public static boolean available() { return available; }
    public static boolean canWrapWorld() { return canWrapWorld; }

    public static boolean isPlot(Level level, double x, double z) {
        return available && isPlotChunk(level, Mth.floor(x) >> 4, Mth.floor(z) >> 4);
    }

    public static boolean isPlotChunk(Level level, int x, int z) {
        if (!available) return false;
        try {
            Object container = Access.CONTAINER.invokeExact(level);
            // Check the reserved range, including unallocated plots during assembly.
            return container != null && (boolean) Access.IN_BOUNDS.invokeExact(container, x, z);
        } catch (RuntimeException | Error error) {
            throw error;
        } catch (Throwable error) {
            throw new IllegalStateException("BorderWarp could not check Sable plot coordinates", error);
        }
    }

    private static final class Access {
        static final MethodHandle CONTAINER, IN_BOUNDS;
        static {
            try {
                var type = SableWorldAccess.type("dev.ryanhcode.sable.api.sublevel.SubLevelContainer");
                var lookup = MethodHandles.publicLookup();
                CONTAINER = lookup.findStatic(type, "getContainer", MethodType.methodType(type, Level.class))
                        .asType(MethodType.methodType(Object.class, Level.class));
                IN_BOUNDS = lookup.findVirtual(type, "inBounds", MethodType.methodType(boolean.class, int.class, int.class))
                        .asType(MethodType.methodType(boolean.class, Object.class, int.class, int.class));
            } catch (ReflectiveOperationException error) { throw new ExceptionInInitializerError(error); }
        }
    }

    private SableCoordinates() {}
}
