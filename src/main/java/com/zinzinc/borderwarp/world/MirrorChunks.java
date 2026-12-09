package com.zinzinc.borderwarp.world;

import com.zinzinc.borderwarp.BoundaryConfig;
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
        final Set<Long> retained = new HashSet<>();
        boolean rebased;
        java.util.List<ChunkPos> queuedImages = java.util.List.of();
        View(ServerLevel level) { this.level = level; }
    }

    /** 原版发送队列以真实区块为键，不能区分同一来源的多个映像，因此维护每玩家独立视图队列。 */
    public static void queue(ServerPlayer player) {
        WrapBounds bounds = Topology.bounds(player.level());
        if (bounds == null) return;
        View view = VIEWS.computeIfAbsent(player.getUUID(), ignored -> new View(player.serverLevel()));
        int radius = Math.clamp(Math.min(player.server.getPlayerList().getViewDistance(), player.requestedViewDistance()), 2, 32);
        // After a wrap, raw vanilla subscriptions can overlap the previous view while
        // referring to a different continuous client image. Fill canonical holes too.
        view.queuedImages = ChunkImages.around(bounds, player.chunkPosition(), radius, view.rebased);
    }

    public static void sentCanonical(ServerPlayer player, ChunkPos pos) {
        if (Topology.bounds(player.level()) == null) return;
        View view = VIEWS.computeIfAbsent(player.getUUID(), ignored -> new View(player.serverLevel()));
        view.retained.add(pos.toLong());
        view.sent.remove(pos.toLong());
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
        long image = ChunkPos.asLong(imageX, imageZ);
        return view.sent.containsKey(image) || view.retained.contains(image);
    }

    /** Preserve the client's known chunks in the server's new coordinate frame. No chunk data moves. */
    public static void rebase(ServerPlayer player, int dx, int dz) {
        var bounds = Topology.bounds(player.level());
        if (bounds == null) return;
        View view = VIEWS.computeIfAbsent(player.getUUID(), ignored -> new View(player.serverLevel()));
        view.rebased = true;
        var known = new HashMap<>(view.sent);
        long now = player.level().getGameTime();
        var sources = SOURCES.getOrDefault(player.serverLevel(), Map.of());
        for (long key : view.retained) {
            var source = sources.get(key);
            known.putIfAbsent(key, new Sent(source == null ? 0 : source.revision, now));
        }
        // Only actual sends prove client knowledge. A vanilla subscription can still
        // refer to the previous display frame after an earlier wrap.
        view.sent.clear();
        view.retained.clear();
        known.forEach((key, sent) -> {
            var old = new ChunkPos(key);
            int x = old.x + (dx >> 4), z = old.z + (dz >> 4);
            long shifted = ChunkPos.asLong(x, z);
            if (bounds.containsChunk(x, z)) view.retained.add(shifted);
            else view.sent.put(shifted, sent);
        });
    }

    public static boolean consumeRetained(ServerPlayer player, ChunkPos pos) {
        View view = VIEWS.get(player.getUUID());
        // Known images stay known after suppressing a duplicate vanilla packet.
        return view != null && view.level == player.level()
                && (view.retained.contains(pos.toLong()) || view.sent.containsKey(pos.toLong()));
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
            view.retained.removeIf(key -> {
                var pos = new ChunkPos(key);
                return !ChunkTrackingView.isWithinDistance(center.x, center.z, radius, pos.x, pos.z, true);
            });
            queue(player);
            var images = new ArrayList<>(view.queuedImages);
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
                if (bounds.containsChunk(image.x, image.z) && view.retained.contains(image.toLong())) continue;
                ChunkPos canonical = new ChunkPos(bounds.chunkX(image.x), bounds.chunkZ(image.z));
                wanted.add(canonical.toLong());
                Source source = sources.get(canonical.toLong());
                if (source == null && loads < BoundaryConfig.CHUNKS_PER_TICK.get() && pending < 64) {
                    // FULL futures are polled on later ticks; never join an unfinished generation job.
                    level.getChunkSource().addRegionTicket(TICKET, canonical, 2, canonical);
                    // 1.21.1 的 getChunkFuture 在主线程会 managedBlock；从工作线程调用才返回非阻塞 future。
                    // ticket 仍在主线程添加，来源/订阅 map 也只在主线程访问。
                    var ready = CompletableFuture.supplyAsync(() -> level.getChunkSource()
                                    .getChunkFuture(canonical.x, canonical.z, ChunkStatus.FULL, true))
                            .thenCompose(future -> future)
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
                if (source == null || sends >= BoundaryConfig.CHUNKS_PER_TICK.get()) continue;
                LevelChunk chunk = source.chunk();
                if (chunk == null) continue;
                Sent sent = view.sent.get(image.toLong());
                if (sent != null && sent.revision == source.revision && now - sent.time < BoundaryConfig.REFRESH_TICKS.get()) continue;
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
