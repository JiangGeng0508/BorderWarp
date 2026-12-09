package com.zinzinc.borderwarp.client;

import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.compat.SableCoordinates;
import com.zinzinc.borderwarp.network.WrapPayload;
import com.zinzinc.borderwarp.world.ViewOffset;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/** Network-boundary conversion. A wrap never copies chunks, light arrays, or render buffers. */
public final class ClientView {
    private static ClientLevel viewLevel;
    private static ViewOffset offset = ViewOffset.ZERO;

    public static ViewOffset offset() {
        var level = Minecraft.getInstance().level;
        if (level != viewLevel) { clear(); viewLevel = level; }
        return offset;
    }

    public static void prepare(WrapPayload payload) {
        offset();
        var bounds = viewLevel == null ? null : Topology.bounds(viewLevel);
        if (bounds == null || (payload.dx() == 0 && payload.dz() == 0)
                || payload.dx() % bounds.width() != 0 || payload.dz() % bounds.depth() != 0) return;
        offset = offset.afterWrap(payload.dx(), payload.dz());
        // 不再等待原版传送包；本地玩家已经通过预测处于连续显示坐标。
    }

    public static Vec3 image(double x, double y, double z) {
        var minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) return new Vec3(x, y, z);
        if (SableCoordinates.isPlot(minecraft.level, x, z)) return new Vec3(x, y, z);
        var frame = offset();
        return Topology.nearest(minecraft.level, new Vec3(frame.clientX(x), y, frame.clientZ(z)), minecraft.player.position());
    }

    public static BlockPos image(BlockPos pos) {
        return BlockPos.containing(image(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5));
    }

    public static ChunkPos chunk(ChunkPos pos) {
        var frame = offset();
        if (viewLevel != null && SableCoordinates.isPlotChunk(viewLevel, pos.x, pos.z)) return pos;
        return new ChunkPos(frame.chunkX(pos.x), frame.chunkZ(pos.z));
    }

    public static boolean keepVisibleChunk(ChunkPos pos) {
        var minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null || Topology.bounds(minecraft.level) == null) return false;
        var center = minecraft.player.chunkPosition();
        int radius = minecraft.options.getEffectiveRenderDistance() + 1;
        return Math.abs(pos.x - center.x) <= radius && Math.abs(pos.z - center.z) <= radius
                && minecraft.level.getChunkSource().getChunk(pos.x, pos.z, false) != null;
    }

    public static void clear() { viewLevel = null; offset = ViewOffset.ZERO; }
    private ClientView() {}
}
