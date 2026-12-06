package com.zinzinc.borderwarp.world;

import com.zinzinc.borderwarp.Config;
import com.zinzinc.borderwarp.BorderWarp;
import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.mixin.ChunkPacketAccessor;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkResult;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Sends transient vanilla chunk images. Mirror chunks never enter the server's chunk store. Server thread only. */
public final class MirrorChunks {
    private static final TicketType<ChunkPos> TICKET = TicketType.create("borderwarp_mirror", Comparator.comparingLong(ChunkPos::toLong));
    private static final Map<ServerLevel, Map<Long, Source>> SOURCES = new IdentityHashMap<>();
    private static final Map<UUID, View> VIEWS = new HashMap<>();

    private static final class Source {
        final CompletableFuture<ChunkResult<ChunkAccess>> future;
        long revision;
        Source(CompletableFuture<ChunkResult<ChunkAccess>> future) { this.future = future; }
        LevelChunk chunk() {
            if (!future.isDone() || future.isCompletedExceptionally()) return null;
            return future.getNow(null).orElse(null) instanceof LevelChunk chunk ? chunk : null;
        }
    }
    private record Sent(long revision, long time) {}
    private static final class View {
        final ServerLevel level;
        final Map<Long, Sent> sent = new HashMap<>();
        View(ServerLevel level) { this.level = level; }
    }

    public static void dirty(ServerLevel level, BlockPos pos) {
        Map<Long, Source> sources = SOURCES.get(level);
        if (sources == null) return;
        Source source = sources.get(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
        if (source != null) source.revision++;
    }

    public static boolean hasImage(ServerPlayer player, int sourceX, int sourceZ) {
        View view = VIEWS.get(player.getUUID());
        WrapBounds bounds = Topology.bounds(player.level());
        if (view == null || bounds == null || view.level != player.level()) return false;
        int imageX = (int) Math.floor(bounds.nearestX(sourceX * 16.0 + 8, player.getX()) / 16);
        int imageZ = (int) Math.floor(bounds.nearestZ(sourceZ * 16.0 + 8, player.getZ()) / 16);
        return view.sent.containsKey(ChunkPos.asLong(imageX, imageZ));
    }

    public static void tick(MinecraftServer server) {
        Map<ServerLevel, Set<Long>> wantedSources = new IdentityHashMap<>();
        Set<UUID> online = new HashSet<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            online.add(player.getUUID());
            ServerLevel level = player.serverLevel();
            WrapBounds bounds = Topology.bounds(level);
            if (bounds == null) { forget(player); continue; }
            View view = VIEWS.computeIfAbsent(player.getUUID(), ignored -> new View(level));
            if (view.level != level) {
                forget(player);
                view = new View(level);
                VIEWS.put(player.getUUID(), view);
            }
            int radius = Math.clamp(Math.min(server.getPlayerList().getViewDistance(), player.requestedViewDistance()), 2, 32);
            ChunkPos center = player.chunkPosition();
            var images = new ArrayList<ChunkPos>();
            for (int x = center.x - radius - 1; x <= center.x + radius + 1; x++) {
                for (int z = center.z - radius - 1; z <= center.z + radius + 1; z++) {
                    if (!bounds.containsChunk(x, z) && ChunkTrackingView.isWithinDistance(center.x, center.z, radius, x, z, true)) {
                        images.add(new ChunkPos(x, z));
                    }
                }
            }
            View currentView = view;
            images.sort(Comparator.<ChunkPos>comparingLong(pos -> {
                Sent sent = currentView.sent.get(pos.toLong());
                return sent == null ? Long.MIN_VALUE : sent.time;
            }).thenComparingInt(center::distanceSquared));
            Set<Long> wantedImages = new HashSet<>();
            Set<Long> wanted = wantedSources.computeIfAbsent(level, ignored -> new HashSet<>());
            Map<Long, Source> sources = SOURCES.computeIfAbsent(level, ignored -> new HashMap<>());
            int loads = 0, sends = 0;
            long pending = sources.values().stream().filter(source -> !source.future.isDone()).count();
            long now = level.getGameTime();
            for (ChunkPos image : images) {
                wantedImages.add(image.toLong());
                ChunkPos canonical = new ChunkPos(bounds.chunkX(image.x), bounds.chunkZ(image.z));
                wanted.add(canonical.toLong());
                Source source = sources.get(canonical.toLong());
                if (source == null && loads < Config.CHUNKS_PER_TICK.get() && pending < 64) {
                    // FULL futures are polled on later ticks; never join an unfinished generation job.
                    level.getChunkSource().addRegionTicket(TICKET, canonical, 2, canonical);
                    var ready = level.getChunkSource().getChunkFuture(canonical.x, canonical.z, ChunkStatus.FULL, true)
                            .thenComposeAsync(result -> level.getChunkSource().getLightEngine()
                                    .waitForPendingTasks(canonical.x, canonical.z).thenApply(ignored -> result), server);
                    ready.whenComplete((result, error) -> {
                        if (error != null) BorderWarp.LOGGER.error("Failed to prepare BorderWarp mirror source {} in {}",
                                canonical, level.dimension().location(), error);
                    });
                    source = new Source(ready);
                    sources.put(canonical.toLong(), source);
                    loads++;
                    pending++;
                }
                if (source == null || sends >= Config.CHUNKS_PER_TICK.get()) continue;
                LevelChunk chunk = source.chunk();
                if (chunk == null) continue;
                Sent sent = view.sent.get(image.toLong());
                if (sent != null && sent.revision == source.revision && now - sent.time < Config.REFRESH_TICKS.get()) continue;
                var packet = new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null);
                ((ChunkPacketAccessor) packet).borderwarp$setX(image.x);
                ((ChunkPacketAccessor) packet).borderwarp$setZ(image.z);
                player.connection.send(packet);
                view.sent.put(image.toLong(), new Sent(source.revision, now));
                sends++;
            }
            var iterator = view.sent.keySet().iterator();
            while (iterator.hasNext()) {
                long key = iterator.next();
                if (!wantedImages.contains(key)) {
                    // The client's cache has already dropped out-of-range images when its center moves.
                    player.connection.send(new ClientboundForgetLevelChunkPacket(new ChunkPos(key)));
                    iterator.remove();
                }
            }
        }
        VIEWS.keySet().retainAll(online);
        SOURCES.forEach((level, sources) -> {
            Set<Long> wanted = wantedSources.getOrDefault(level, Set.of());
            var iterator = sources.keySet().iterator();
            while (iterator.hasNext()) {
                long key = iterator.next();
                if (!wanted.contains(key)) {
                    ChunkPos pos = new ChunkPos(key);
                    level.getChunkSource().removeRegionTicket(TICKET, pos, 2, pos);
                    iterator.remove();
                }
            }
        });
    }

    public static void forget(ServerPlayer player) { VIEWS.remove(player.getUUID()); }
    public static void clear() { SOURCES.clear(); VIEWS.clear(); }
    private MirrorChunks() {}
}
