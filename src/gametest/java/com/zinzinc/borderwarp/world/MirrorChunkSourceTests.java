package com.zinzinc.borderwarp.world;

import com.zinzinc.borderwarp.Topology;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ChunkResult;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("borderwarp")
@PrefixGameTestTemplate(false)
public final class MirrorChunkSourceTests {
    @GameTest(template = "empty")
    public static void stationaryRebasedViewReusesItsSubscriptions(GameTestHelper helper) {
        var view = new MirrorChunks.View(helper.getLevel());
        view.rebased = true;
        var bounds = new WrapBounds(-128, 128, -128, 128);
        var center = new ChunkPos(-8, 0);
        helper.assertTrue(view.update(bounds, center, 32) && view.images.size() == 3653,
                "Expected the full view after rebasing");
        Object firstImage = view.images.get(center.toLong());
        helper.assertTrue(!view.update(bounds, new ChunkPos(center.toLong()), 32)
                && firstImage != null && firstImage == view.images.get(center.toLong()), "Stationary view must reuse its images");

        var moved = new ChunkPos(-8, 1);
        helper.assertTrue(view.update(bounds, moved, 32) && view.images.firstLongKey() == moved.toLong(),
                "Moving to another chunk must rebuild nearest-first order");
        helper.assertTrue(view.update(bounds, moved, 4) && view.images.size() < 3653,
                "A changed view distance must rebuild the subscription");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void retriesFailedRequestsWithoutReplacingTheSource(GameTestHelper helper) {
        var source = new MirrorChunks.Source();
        var first = new CompletableFuture<ChunkResult<ChunkAccess>>();
        source.start(first, 100);
        helper.assertTrue(source.pending() && !source.shouldRetry(120), "Pending requests must not be duplicated");
        first.completeExceptionally(new IllegalStateException("temporary load failure"));
        helper.assertTrue(source.chunk() == null && !source.shouldRetry(119) && source.shouldRetry(120),
                "Exceptional completion must retry after backoff");

        source.start(CompletableFuture.completedFuture(ChunkResult.error("temporarily unavailable")), 120);
        helper.assertTrue(source.chunk() == null && !source.shouldRetry(159) && source.shouldRetry(160),
                "Unsuccessful completion must also retry with increasing backoff");
        var third = new CompletableFuture<ChunkResult<ChunkAccess>>();
        source.start(third, 160);
        third.cancel(false);
        helper.assertTrue(source.shouldRetry(240), "A cancelled request must be retryable");

        LevelChunk loaded;
        var previous = Topology.server();
        try {
            Topology.setServer(Topology.Settings.DISABLED);
            loaded = helper.getLevel().getChunkAt(helper.absolutePos(BlockPos.ZERO));
        } finally {
            Topology.setServer(previous);
        }
        source.start(CompletableFuture.completedFuture(ChunkResult.of(loaded)), 240);
        helper.assertTrue(source.chunk() == loaded && !source.shouldRetry(500),
                "A successful retry must make the chunk available and stop retries");
        helper.succeed();
    }
}
