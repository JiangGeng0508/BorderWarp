package com.zinzinc.borderwarp.world;

import com.zinzinc.borderwarp.BoundaryConfig;
import com.zinzinc.borderwarp.BorderWarp;
import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.mixin.ChunkPacketAccessor;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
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
    private static final Map<ServerLevel, Long2ObjectMap<Source>> SOURCES = new IdentityHashMap<>();
    private static final Map<UUID, View> VIEWS = new HashMap<>();

    static final class Source {
        private CompletableFuture<ChunkResult<ChunkAccess>> future;
        private long retryAt;
        private int retryDelay = 20;
        long revision;

        void start(CompletableFuture<ChunkResult<ChunkAccess>> future, long now) {
            this.future = future;
            retryAt = now + retryDelay;
            retryDelay = Math.min(200, retryDelay * 2);
        }

        boolean pending() { return !future.isDone(); }

        boolean shouldRetry(long now) { return now >= retryAt && !pending() && chunk() == null; }

        LevelChunk chunk() {
            if (pending() || future.isCompletedExceptionally()) return null;
            var result = future.getNow(null);
            return result != null && result.orElse(null) instanceof LevelChunk chunk ? chunk : null;
        }
    }

    private record Sent(long revision, long time) {}
    private record Image(ChunkPos position, ChunkPos source, long key, long sourceKey) {
        Image(ChunkPos position, ChunkPos source) { this(position, source, position.toLong(), source.toLong()); }
    }

    static final class View {
        final ServerLevel level;
        final Long2ObjectLinkedOpenHashMap<Sent> sent = new Long2ObjectLinkedOpenHashMap<>();
        final LongSet retained = new LongOpenHashSet();
        final Long2ObjectLinkedOpenHashMap<Image> images = new Long2ObjectLinkedOpenHashMap<>();
        boolean rebased;
        private WrapBounds bounds;
        private ChunkPos center;
        private int radius;

        View(ServerLevel level) { this.level = level; }

        boolean update(WrapBounds bounds, ChunkPos center, int radius) {
            if (bounds.equals(this.bounds) && center.equals(this.center) && radius == this.radius) return false;
            this.bounds = bounds;
            this.center = center;
            this.radius = radius;
            // After a wrap, fill canonical holes as well as opposite-side images.
            var positions = ChunkImages.around(bounds, center, radius, rebased);
            positions.sort(Comparator.comparingInt(center::distanceSquared));
            images.clear();
            for (ChunkPos position : positions) {
                var image = new Image(position, new ChunkPos(bounds.chunkX(position.x), bounds.chunkZ(position.z)));
                images.put(image.key, image);
            }
            retained.removeIf((long key) -> {
                var pos = new ChunkPos(key);
                return !ChunkTrackingView.isWithinDistance(center.x, center.z, radius, pos.x, pos.z, true);
            });
            return true;
        }
    }

    private static View viewFor(ServerPlayer player) {
        View view = VIEWS.get(player.getUUID());
        if (view != null && view.level == player.level()) return view;
        view = new View(player.serverLevel());
        VIEWS.put(player.getUUID(), view);
        return view;
    }

    public static void sentCanonical(ServerPlayer player, ChunkPos pos) {
        if (Topology.bounds(player.level()) == null) return;
        View view = viewFor(player);
        view.retained.add(pos.toLong());
        view.sent.remove(pos.toLong());
    }

    public static void dirty(ServerLevel level, BlockPos pos) {
        Long2ObjectMap<Source> sources = SOURCES.get(level);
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
        View view = viewFor(player);
        view.rebased = true;
        view.bounds = null;
        var known = new Long2ObjectLinkedOpenHashMap<>(view.sent);
        long now = player.level().getGameTime();
        var sources = SOURCES.get(player.serverLevel());
        for (long key : view.retained) {
            var source = sources == null ? null : sources.get(key);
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
        if (Topology.server().bounds() == null && VIEWS.isEmpty() && SOURCES.isEmpty()) return;
        Map<ServerLevel, LongSet> wantedSources = new IdentityHashMap<>();
        Set<UUID> online = new HashSet<>();
        int budget = BoundaryConfig.CHUNKS_PER_TICK.get();
        int refreshTicks = BoundaryConfig.REFRESH_TICKS.get();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            online.add(player.getUUID());
            ServerLevel level = player.serverLevel();
            WrapBounds bounds = Topology.bounds(level);
            if (bounds == null) { forget(player); continue; }
            View view = viewFor(player);
            int radius = Math.clamp(Math.min(server.getPlayerList().getViewDistance(), player.requestedViewDistance()), 2, 32);
            if (view.update(bounds, player.chunkPosition(), radius)) {
                view.sent.keySet().removeIf((long key) -> {
                    if (view.images.containsKey(key)) return false;
                    player.connection.send(new ClientboundForgetLevelChunkPacket(new ChunkPos(key)));
                    return true;
                });
            }
            LongSet wanted = wantedSources.computeIfAbsent(level, ignored -> new LongOpenHashSet());
            var sources = SOURCES.computeIfAbsent(level, ignored -> new Long2ObjectOpenHashMap<>());
            int loads = 0, sends = 0;
            long pending = sources.values().stream().filter(Source::pending).count();
            long now = level.getGameTime();
            for (Image image : view.images.values()) {
                if (image.key == image.sourceKey && view.retained.contains(image.key)) continue;
                wanted.add(image.sourceKey);
                Source source = sources.get(image.sourceKey);
                if (loads < budget && pending < 64 && (source == null || source.shouldRetry(now))) {
                    if (source == null) {
                        level.getChunkSource().addRegionTicket(TICKET, image.source, 2, image.source);
                        source = new Source();
                        sources.put(image.sourceKey, source);
                    }
                    source.start(prepare(level, image.source), now);
                    loads++;
                    pending++;
                }
                if (source == null || sends >= budget || view.sent.containsKey(image.key)) continue;
                LevelChunk chunk = source.chunk();
                if (chunk == null) continue;
                send(player, image.position, chunk);
                view.sent.put(image.key, new Sent(source.revision, now));
                sends++;
            }
            if (sends < budget) refresh(player, view, sources, budget - sends, refreshTicks, now);
        }
        VIEWS.keySet().retainAll(online);
        SOURCES.forEach((level, sources) -> {
            LongSet wanted = wantedSources.get(level);
            var iterator = sources.keySet().iterator();
            while (iterator.hasNext()) {
                long key = iterator.nextLong();
                if (wanted == null || !wanted.contains(key)) {
                    ChunkPos pos = new ChunkPos(key);
                    level.getChunkSource().removeRegionTicket(TICKET, pos, 2, pos);
                    iterator.remove();
                }
            }
        });
    }

    private static void refresh(ServerPlayer player, View view, Long2ObjectMap<Source> sources,
            int budget, int refreshTicks, long now) {
        // The send order is already oldest first. Move only refreshed entries to the end.
        var refreshed = new LongArrayList();
        var iterator = view.sent.long2ObjectEntrySet().fastIterator();
        while (refreshed.size() < budget && iterator.hasNext()) {
            var entry = iterator.next();
            Image image = view.images.get(entry.getLongKey());
            Source source = sources.get(image.sourceKey);
            if (source == null) continue;
            Sent sent = entry.getValue();
            if (sent.revision == source.revision && now - sent.time < refreshTicks) continue;
            LevelChunk chunk = source.chunk();
            if (chunk == null) continue;
            send(player, image.position, chunk);
            entry.setValue(new Sent(source.revision, now));
            refreshed.add(image.key);
        }
        for (int i = 0; i < refreshed.size(); i++) {
            long key = refreshed.getLong(i);
            view.sent.putAndMoveToLast(key, view.sent.get(key));
        }
    }

    private static void send(ServerPlayer player, ChunkPos position, LevelChunk chunk) {
        var packet = new ClientboundLevelChunkWithLightPacket(chunk, player.serverLevel().getLightEngine(), null, null);
        ((ChunkPacketAccessor) packet).borderwarp$setX(position.x);
        ((ChunkPacketAccessor) packet).borderwarp$setZ(position.z);
        player.connection.send(packet);
    }

    private static CompletableFuture<ChunkResult<ChunkAccess>> prepare(ServerLevel level, ChunkPos canonical) {
        // The 1.21.1 main-thread entry point blocks. Submit from a worker and poll later.
        return CompletableFuture.supplyAsync(() -> level.getChunkSource()
                        .getChunkFuture(canonical.x, canonical.z, ChunkStatus.FULL, true))
                .thenCompose(future -> future)
                .thenComposeAsync(result -> {
                    if (result.orElse(null) instanceof LevelChunk) {
                        return level.getChunkSource().getLightEngine().waitForPendingTasks(canonical.x, canonical.z)
                                .thenApply(ignored -> result);
                    }
                    return CompletableFuture.completedFuture(result);
                }, level.getServer())
                .whenComplete((result, error) -> {
                    if (error != null) {
                        BorderWarp.LOGGER.warn("Failed to prepare BorderWarp mirror source {} in {}",
                                canonical, level.dimension().location(), error);
                    } else if (!(result.orElse(null) instanceof LevelChunk)) {
                        BorderWarp.LOGGER.warn("BorderWarp mirror source {} in {} was unavailable: {}",
                                canonical, level.dimension().location(), result.getError());
                    }
                });
    }

    public static void forget(ServerPlayer player) { VIEWS.remove(player.getUUID()); }
    public static void clear() { SOURCES.clear(); VIEWS.clear(); }
    private MirrorChunks() {}
}
