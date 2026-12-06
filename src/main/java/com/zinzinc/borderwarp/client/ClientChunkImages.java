package com.zinzinc.borderwarp.client;

import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.mixin.ChunkPacketAccessor;
import com.zinzinc.borderwarp.network.WrapPayload;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Translates the live client view and its compiled terrain together on an explicit seam crossing. */
public final class ClientChunkImages {
    private static ClientLevel pendingLevel;
    private static WrapPayload pending;
    private static ClientLevel rebasedLevel;
    private static long lightUntil;

    public static void prepare(WrapPayload payload) {
        clear();
        var level = Minecraft.getInstance().level;
        var bounds = level == null ? null : Topology.bounds(level);
        if (bounds == null || (payload.dx() == 0 && payload.dz() == 0)
                || payload.dx() % bounds.width() != 0 || payload.dz() % bounds.depth() != 0) return;
        pendingLevel = level;
        pending = payload;
    }

    public static boolean rebase(double oldX, double oldZ, double newX, double newZ) {
        var minecraft = Minecraft.getInstance();
        var level = minecraft.level;
        var shift = pending;
        boolean sameLevel = level != null && level == pendingLevel;
        clear();
        if (!sameLevel || shift == null) return false;
        // The server marks wraps explicitly: prediction error and high movement speeds must not
        // prevent migration, and ordinary /tp corrections must not translate the render grid.
        flushLight(level);
        int centerX = (int) Math.floor(oldX / 16), centerZ = (int) Math.floor(oldZ / 16);
        int targetX = (int) Math.floor(newX / 16), targetZ = (int) Math.floor(newZ / 16);
        int chunksX = shift.dx() >> 4, chunksZ = shift.dz() >> 4;
        int radius = minecraft.options.getEffectiveRenderDistance() + 3;
        var snapshots = new ArrayList<ClientboundLevelChunkWithLightPacket>();
        // Snapshot EVERY live chunk before replacing any storage slots. A bounded packet history
        // can miss visible chunks, and replaying old packets can undo incremental block edits.
        for (int x = centerX - radius; x <= centerX + radius; x++) {
            for (int z = centerZ - radius; z <= centerZ + radius; z++) {
                if (Math.abs(x + chunksX - targetX) > radius || Math.abs(z + chunksZ - targetZ) > radius) continue;
                var live = level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
                if (live == null) continue;
                var image = new ClientboundLevelChunkWithLightPacket(live, level.getLightEngine(), null, null);
                ((ChunkPacketAccessor) image).borderwarp$setX(x + chunksX);
                ((ChunkPacketAccessor) image).borderwarp$setZ(z + chunksZ);
                snapshots.add(image);
            }
        }
        level.getChunkSource().updateViewCenter(targetX, targetZ);
        for (var image : snapshots) minecraft.getConnection().handleLevelChunkWithLight(image);
        // Vanilla normally amortizes this queue across frames. The translated view needs its light
        // immediately, including when the new storage slots displaced overlapping old images.
        flushLight(level);
        ((RebasableLevelRenderer) minecraft.levelRenderer).borderwarp$rebase(shift.dx(), shift.dz());
        rebasedLevel = level;
        lightUntil = level.getGameTime() + 40;
        return true;
    }

    public static boolean pollLightAfterWrap(ClientLevel level) {
        if (level != rebasedLevel || level.getGameTime() >= lightUntil) return false;
        // Destination packets follow the teleport. Do not let their lighting lag behind freshly
        // rebuilt meshes while vanilla only drains a fraction of a large light-update queue.
        while (!level.isLightUpdateQueueEmpty()) level.pollLightUpdates();
        return true;
    }

    public static boolean keepRebasedChunk(ChunkPos pos) {
        var minecraft = Minecraft.getInstance();
        var level = minecraft.level;
        if (level == null || level != rebasedLevel || level.getGameTime() >= lightUntil || minecraft.player == null) return false;
        int radius = minecraft.options.getEffectiveRenderDistance() + 1;
        var center = minecraft.player.chunkPosition();
        return Math.abs(pos.x - center.x) <= radius && Math.abs(pos.z - center.z) <= radius
                && level.getChunkSource().getChunk(pos.x, pos.z, false) != null;
    }

    private static void flushLight(ClientLevel level) {
        while (!level.isLightUpdateQueueEmpty()) level.pollLightUpdates();
        level.getLightEngine().runLightUpdates();
    }

    public static void clear() { pending = null; pendingLevel = null; rebasedLevel = null; lightUntil = 0; }
    private ClientChunkImages() {}
}
