package com.zinzinc.borderwarp.test;

import com.zinzinc.borderwarp.BorderWarp;
import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.client.ClientView;
import com.zinzinc.borderwarp.world.ViewOffset;
import it.unimi.dsi.fastutil.shorts.ShortArraySet;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;

/** 真正加载 NeoVoxy/Sodium 的独立回归；通过反射避免把它们变成发布依赖。 */
final class VoxyCompatibilitySmoke {
    private static int phase, ticks;
    private static Object engine;
    private static LevelChunk imageChunk;
    private static ViewOffset beforeCrossing;
    private static String wrappedSave, normalSave;
    private static final BlockPos PROBE = new BlockPos(129, 150, 0);
    private static final AtomicBoolean GENERATOR_CHECKED = new AtomicBoolean();
    private static final AtomicReference<Throwable> SERVER_FAILURE = new AtomicReference<>();

    static void tick(Minecraft minecraft) {
        try {
            if (++ticks > 1200) throw new AssertionError("Voxy smoke timeout at phase " + phase
                    + ", player=" + minecraft.player.position() + ", offset=" + ClientView.offset()
                    + ", block=" + minecraft.level.getBlockState(PROBE) + ", voxel=" + (engine == null ? null : voxel(PROBE)));
            if (SERVER_FAILURE.get() != null) throw new AssertionError("Voxy server probe failed", SERVER_FAILURE.get());
            if (!Topology.clientReady()) return;
            if (phase >= 5) {
                checkSaveSelection(minecraft);
                return;
            }
            require(Topology.bounds(minecraft.level) != null, "selected wrapped preset activates on login");
            if (phase == 0) {
                if (ticks < 100 || minecraft.player.getY() < 150 || !minecraft.level.getBlockState(PROBE).is(Blocks.LIME_CONCRETE)) return;
                engine = engine(minecraft);
                if (engine == null) return;
                require(worldId(minecraft).contains("_borderwarp_view_v1_-128_128_-128_128"), "isolated topology cache");
                require(!(boolean) Class.forName("me.cortex.voxy.client.VoxyClientNetwork").getMethod("isServerAuthoritative").invoke(null), "local ingest mode");
                imageChunk = minecraft.level.getChunkSource().getChunk(8, 0, false);
                if (!(boolean) Class.forName("me.cortex.voxy.common.world.service.VoxelIngestService")
                        .getMethod("tryAutoIngestChunk", LevelChunk.class).invoke(null, imageChunk)) return;
                minecraft.getSingleplayerServer().execute(() -> {
                    try {
                        var manager = Class.forName("me.cortex.voxy.client.distgen.DistantGenerationManager");
                        var field = manager.getDeclaredField("GENERATORS");
                        field.setAccessible(true);
                        var generator = ((Map<?, ?>) field.get(null)).get(minecraft.getSingleplayerServer().overworld());
                        require(generator != null, "background generator present for admission probe");
                        var inFlight = generator.getClass().getDeclaredField("inFlight");
                        inFlight.setAccessible(true);
                        require(((Map<?, ?>) inFlight.get(generator)).isEmpty(), "wrapped generator has no tickets/jobs");
                        GENERATOR_CHECKED.set(true);
                    } catch (Throwable failure) { SERVER_FAILURE.set(failure); }
                });
                next();
            } else if (phase == 1) {
                if (!GENERATOR_CHECKED.get() || !voxel(PROBE).is(Blocks.LIME_CONCRETE)) return;
                BorderWarp.LOGGER.info("VOXY SMOKE PASS: isolated cache, view voxel ingestion and no canonical generation");
                minecraft.gameMode.startDestroyBlock(new BlockPos(128, 151, 0), Direction.WEST);
                next();
            } else if (phase == 2) {
                if (ticks < 20 || !minecraft.level.getBlockState(new BlockPos(128, 151, 0)).isAir()) return;
                beforeCrossing = ClientView.offset();
                minecraft.options.keyUp.setDown(true);
                next();
            } else if (phase == 3) {
                if (ClientView.offset().equals(beforeCrossing)) return;
                minecraft.options.keyUp.setDown(false);
                require(ClientView.offset().x() - beforeCrossing.x() == 256
                        && ClientView.offset().z() == beforeCrossing.z(), "forward movement crossed the X seam");
                require(engine(minecraft) == engine, "same Voxy engine across seam");
                require(minecraft.level.getChunkSource().getChunk(8, 0, false) == imageChunk, "same client chunk across seam");
                BorderWarp.LOGGER.info("VOXY SMOKE PASS: seam retained Voxy engine and client chunk");
                var server = minecraft.getSingleplayerServer();
                var uuid = minecraft.player.getUUID();
                server.execute(() -> {
                    try {
                        var level = server.overworld();
                        var real = Topology.canonical(level, PROBE);
                        level.setBlock(real, Blocks.GOLD_BLOCK.defaultBlockState(), 2);
                        var section = level.getChunkAt(real).getSection(level.getSectionIndex(real.getY()));
                        var packet = new ClientboundSectionBlocksUpdatePacket(SectionPos.of(real),
                                new ShortArraySet(new short[]{SectionPos.sectionRelativePos(real)}), section);
                        packet.runUpdates((pos, state) -> require(pos.equals(real), "server packet consumer stays canonical"));
                        server.getPlayerList().getPlayer(uuid).connection.send(packet);
                    } catch (Throwable failure) { SERVER_FAILURE.set(failure); }
                });
                next();
            } else if (phase == 4) {
                if (!minecraft.level.getBlockState(PROBE).is(Blocks.GOLD_BLOCK) || !voxel(PROBE).is(Blocks.GOLD_BLOCK)) return;
                // Released 0.2.20 jars can also run the baseline smoke. New builds must activate the
                // topology-specific cache and actually reuse a conversion during normal chunk ingestion.
                try {
                    Object cache = engine.getClass().getField("ingestCache").get(engine);
                    require(cache != null, "wrapped engine opts in to terrain reuse");
                    long hits = (long) cache.getClass().getMethod("hits").invoke(cache);
                    require(hits > 0, "real chunk ingestion reused an existing voxelization");
                    BorderWarp.LOGGER.info("VOXY SMOKE PASS: {} section conversions reused", hits);
                } catch (NoSuchFieldException legacy) {
                    BorderWarp.LOGGER.info("VOXY SMOKE: installed NeoVoxy predates section reuse");
                }
                // 重复遍历同一个包，不得累积偏移；这里的区块数据属于视图，包头故意用服务端真实坐标。
                var real = new BlockPos(-127, 150, 0);
                var packet = new ClientboundSectionBlocksUpdatePacket(SectionPos.of(real),
                        new ShortArraySet(new short[]{SectionPos.sectionRelativePos(real)}),
                        imageChunk.getSection(minecraft.level.getSectionIndex(real.getY())));
                for (int i = 0; i < 2; i++) packet.runUpdates((pos, state) -> require(pos.equals(PROBE), "all client packet consumers map exactly once"));
                Screenshot.grab(minecraft.gameDirectory, "voxy-after-wrap.png", minecraft.getMainRenderTarget(), message -> {});
                BorderWarp.LOGGER.info("VOXY SMOKE PASS: bulk packet updated view chunk AND LoD voxel; server coordinates unchanged");
                wrappedSave = minecraft.getSingleplayerServer().getWorldPath(LevelResource.ROOT).normalize().getFileName().toString();
                next();
                engine = null;
                imageChunk = null;
                disconnect(minecraft);
                normalSave = ClientSmokeTest.createWorld(minecraft, WorldPresets.NORMAL, false);
            }
        } catch (ReflectiveOperationException error) { throw new AssertionError("Voxy smoke reflection failed", error); }
    }

    private static void checkSaveSelection(Minecraft minecraft) throws ReflectiveOperationException {
        boolean wrapped = phase == 7;
        require((Topology.bounds(minecraft.level) != null) == wrapped, "client topology must follow the current save");
        require((Topology.bounds(minecraft.getSingleplayerServer().overworld()) != null) == wrapped, "server topology must follow the current save");
        var currentEngine = engine(minecraft);
        if (currentEngine == null) return;
        require(worldId(minecraft).contains("_borderwarp_view_v1_") == wrapped, "only wrapped saves use a view database");
        try {
            var cache = currentEngine.getClass().getField("ingestCache").get(currentEngine);
            require((cache != null) == wrapped, "only wrapped saves allocate the section reuse cache");
        } catch (NoSuchFieldException legacy) { /* Released NeoVoxy builds predate the cache. */ }
        if (wrapped) {
            BorderWarp.LOGGER.info("VOXY SMOKE COMPLETE: normal and wrapped saves retained their topology and cache mode after reopening");
            minecraft.stop();
        } else {
            var folder = phase == 5 ? normalSave : wrappedSave;
            next();
            disconnect(minecraft);
            minecraft.createWorldOpenFlows().openWorld(folder, () -> { throw new AssertionError("Failed to reopen " + folder); });
        }
    }

    private static void disconnect(Minecraft minecraft) {
        minecraft.level.disconnect();
        minecraft.disconnect();
    }

    private static String worldId(Minecraft minecraft) throws ReflectiveOperationException {
        var id = Class.forName("me.cortex.voxy.commonImpl.WorldIdentifier").getMethod("of", Level.class).invoke(null, minecraft.level);
        return (String) id.getClass().getMethod("getWorldId").invoke(id);
    }

    private static Object engine(Minecraft minecraft) throws ReflectiveOperationException {
        var hook = Class.forName("me.cortex.voxy.client.core.IGetVoxyRenderSystem");
        Object renderer = hook.getMethod("voxy$getRenderSystem").invoke(minecraft.levelRenderer);
        return renderer == null ? null : renderer.getClass().getMethod("getEngine").invoke(renderer);
    }

    private static BlockState voxel(BlockPos pos) throws ReflectiveOperationException {
        Object section = engine.getClass().getMethod("acquireIfExists", int.class, int.class, int.class, int.class)
                .invoke(engine, 0, pos.getX() >> 5, pos.getY() >> 5, pos.getZ() >> 5);
        if (section == null) return Blocks.AIR.defaultBlockState();
        try {
            int index = ((pos.getY() & 31) << 10) | ((pos.getZ() & 31) << 5) | (pos.getX() & 31);
            long value = (long) section.getClass().getMethod("get", int.class).invoke(section, index);
            int blockId = (int) ((value >> 27) & ((1 << 20) - 1));
            Object mapper = engine.getClass().getMethod("getMapper").invoke(engine);
            return (BlockState) mapper.getClass().getMethod("getBlockStateFromBlockId", int.class).invoke(mapper, blockId);
        } finally { section.getClass().getMethod("release").invoke(section); }
    }

    private static void require(boolean valid, String message) { if (!valid) throw new AssertionError(message); }
    private static void next() { phase++; ticks = 0; }
    private VoxyCompatibilitySmoke() {}
}
