package com.zinzinc.borderwarp;

import com.zinzinc.borderwarp.network.TopologyPayload;
import com.zinzinc.borderwarp.compat.SableCoordinates;
import com.zinzinc.borderwarp.world.WrapBounds;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Immutable per-session snapshots: client and integrated server must never share configuration state. */
public final class Topology {
    public record Settings(@Nullable WrapBounds bounds, Set<ResourceLocation> dimensions) {
        public static final Settings DISABLED = new Settings(null, Set.of());
        public Settings { dimensions = Set.copyOf(dimensions); }
        public boolean applies(ResourceLocation dimension) { return bounds != null && dimensions.contains(dimension); }
    }

    private static volatile Settings server = Settings.DISABLED;
    private static volatile Settings client = Settings.DISABLED;
    private static volatile boolean clientReady;
    private static java.util.function.BiConsumer<Settings, Settings> clientUpdate = (previous, next) -> {};

    @Nullable
    public static WrapBounds bounds(Level level) {
        Settings settings = level.isClientSide ? client : server;
        return settings.applies(level.dimension().location()) ? settings.bounds() : null;
    }

    @Nullable
    public static WrapBounds bounds(Level level, double x, double z) {
        var bounds = bounds(level);
        return bounds == null || SableCoordinates.isPlot(level, x, z) ? null : bounds;
    }

    @Nullable
    public static WrapBounds chunkBounds(Level level, int x, int z) {
        var bounds = bounds(level);
        return bounds == null || SableCoordinates.isPlotChunk(level, x, z) ? null : bounds;
    }

    public static Settings server() { return server; }
    public static Settings client() { return client; }
    public static boolean clientReady() { return clientReady; }
    public static void onClientUpdate(java.util.function.BiConsumer<Settings, Settings> listener) { clientUpdate = listener; }
    public static void setServer(Settings settings) { server = settings; }
    public static void acceptClient(TopologyPayload payload) {
        Settings previous = client;
        client = payload.settings();
        clientReady = true;
        clientUpdate.accept(previous, client);
    }
    public static void clearClient() { clientReady = false; client = Settings.DISABLED; }

    public static BlockPos canonical(Level level, BlockPos pos) {
        WrapBounds bounds = bounds(level, pos.getX(), pos.getZ());
        if (bounds == null || bounds.contains(pos.getX(), pos.getZ())) return pos;
        return new BlockPos(bounds.blockX(pos.getX()), pos.getY(), bounds.blockZ(pos.getZ()));
    }

    public static Vec3 nearest(Level level, Vec3 position, Vec3 reference) {
        WrapBounds bounds = bounds(level, position.x, position.z);
        if (bounds != null && SableCoordinates.isPlot(level, reference.x, reference.z)) return position;
        return bounds == null ? position : new Vec3(bounds.nearestX(position.x, reference.x), position.y, bounds.nearestZ(position.z, reference.z));
    }

    private Topology() {}
}
