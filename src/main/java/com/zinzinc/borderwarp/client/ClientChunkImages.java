package com.zinzinc.borderwarp.client;

import com.zinzinc.borderwarp.Topology;
import io.netty.buffer.Unpooled;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Bounded packet cache used to populate the new view before a wrap teleport reaches the renderer. */
public final class ClientChunkImages {
    private static final int MAX_BYTES = 32 * 1024 * 1024;
    private static final Map<Long, Cached> CACHE = new LinkedHashMap<>();
    private record Cached(ClientboundLevelChunkWithLightPacket packet, int bytes) {}
    private static ClientLevel cachedLevel;
    private static int bytes;
    private static boolean replaying;

    public static void remember(ClientboundLevelChunkWithLightPacket packet) {
        if (replaying) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level != cachedLevel) { clear(); cachedLevel = level; }
        if (level == null || Topology.bounds(level) == null) return;
        var buffer = packet.getChunkData().getReadBuffer();
        int size;
        try { size = buffer.readableBytes() + 4096; } finally { buffer.release(); }
        size += packet.getLightData().getSkyUpdates().stream().mapToInt(array -> array.length + 24).sum();
        size += packet.getLightData().getBlockUpdates().stream().mapToInt(array -> array.length + 24).sum();
        int[] tags = {0};
        packet.getChunkData().getBlockEntitiesTagsConsumer(packet.getX(), packet.getZ()).accept(
                (pos, type, tag) -> { if (tag != null) tags[0] += tag.sizeInBytes(); });
        size += tags[0];
        var previous = CACHE.remove(ChunkPos.asLong(packet.getX(), packet.getZ()));
        if (previous != null) bytes -= previous.bytes;
        CACHE.put(ChunkPos.asLong(packet.getX(), packet.getZ()), new Cached(packet, size));
        bytes += size;
        var player = Minecraft.getInstance().player;
        while (bytes > MAX_BYTES && !CACHE.isEmpty()) {
            long farthest = CACHE.keySet().iterator().next();
            double distance = -1;
            for (long key : CACHE.keySet()) {
                ChunkPos pos = new ChunkPos(key);
                double dx = pos.getMiddleBlockX() - (player == null ? 0 : player.getX());
                double dz = pos.getMiddleBlockZ() - (player == null ? 0 : player.getZ());
                if (dx * dx + dz * dz > distance) { distance = dx * dx + dz * dz; farthest = key; }
            }
            bytes -= CACHE.remove(farthest).bytes;
        }
    }

    public static void rebase(double oldX, double oldZ, double newX, double newZ) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || level != cachedLevel) return;
        var bounds = Topology.bounds(level);
        if (bounds == null) return;
        double dx = newX - oldX, dz = newZ - oldZ;
        long turnsX = Math.round(dx / bounds.width()), turnsZ = Math.round(dz / bounds.depth());
        if ((turnsX == 0 && turnsZ == 0) || Math.abs(dx - turnsX * bounds.width()) > 0.01
                || Math.abs(dz - turnsZ * bounds.depth()) > 0.01) return;
        int chunksX = (int) (turnsX * (bounds.width() >> 4));
        int chunksZ = (int) (turnsZ * (bounds.depth() >> 4));
        int centerX = (int) Math.floor(newX / 16), centerZ = (int) Math.floor(newZ / 16);
        int radius = minecraft.options.getEffectiveRenderDistance() + 2;
        var snapshots = new ArrayList<Cached>();
        // Rebuild from live chunks so incremental edits since the last full packet cannot be rolled back.
        for (Cached cached : CACHE.values()) {
            int x = cached.packet.getX() + chunksX, z = cached.packet.getZ() + chunksZ;
            if (Math.abs(x - centerX) > radius || Math.abs(z - centerZ) > radius) continue;
            var live = level.getChunkSource().getChunk(cached.packet.getX(), cached.packet.getZ(), ChunkStatus.FULL, false);
            if (live != null) snapshots.add(new Cached(
                    new ClientboundLevelChunkWithLightPacket(live, level.getLightEngine(), null, null), cached.bytes));
        }
        level.getChunkSource().updateViewCenter(centerX, centerZ);
        CACHE.clear(); bytes = 0;
        replaying = true;
        try {
            for (Cached cached : snapshots) {
                int x = cached.packet.getX() + chunksX, z = cached.packet.getZ() + chunksZ;
                if (Math.abs(x - centerX) > radius || Math.abs(z - centerZ) > radius) continue;
                var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
                try {
                    ClientboundLevelChunkWithLightPacket.STREAM_CODEC.encode(buffer, cached.packet);
                    buffer.setInt(0, x); buffer.setInt(4, z);
                    var image = ClientboundLevelChunkWithLightPacket.STREAM_CODEC.decode(buffer);
                    minecraft.getConnection().handleLevelChunkWithLight(image);
                    CACHE.put(ChunkPos.asLong(x, z), new Cached(image, cached.bytes));
                    bytes += cached.bytes;
                } finally { buffer.release(); }
            }
        } finally { replaying = false; }
    }

    public static void clear() { CACHE.clear(); cachedLevel = null; bytes = 0; }
    private ClientChunkImages() {}
}
