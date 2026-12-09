package com.zinzinc.borderwarp.test;

import com.zinzinc.borderwarp.BorderWarp;
import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.client.ClientView;
import com.zinzinc.borderwarp.network.WrapPayload;
import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.fml.ModList;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/** Exercise real packets, continuous chunk identities, frame intervals, and a mob crossing both seams. */
@EventBusSubscriber(modid = "borderwarp", value = Dist.CLIENT)
public final class ClientSeamRegression {
    private static final int[][] DIRECTIONS = {{1,0}, {-1,0}, {0,1}, {0,-1}, {1,1}, {-1,-1}, {1,-1}, {-1,1}, {1,0}, {-1,0}};
    private static final Map<SectionRenderDispatcher.RenderSection, Snapshot> BEFORE = new IdentityHashMap<>();
    private static final Map<ChunkPos, LevelChunk> BEFORE_SODIUM_CHUNKS = new HashMap<>();
    private record Snapshot(BlockPos origin, SectionRenderDispatcher.CompiledSection compiled, LevelChunk chunk) {}
    private static int index = -1, ticks, failures, crossings, scripted, mobSamples;
    private static boolean waiting, finished, installed, cooling;
    private static WrapPayload marked;
    private static Vec3 previous, previousMob;
    private static Entity mobIdentity;
    private static long previousFrame, wrapNanos;
    private static int mobWarmupUntilTick;
    private static double maxWrapMs, maxGapMs, maxMobStep;
    private static final ArrayDeque<String> MOB_TRACE = new ArrayDeque<>();
    private static int previousMobTick;
    private static final Field VISIBLE = field("visibleSections");

    @SubscribeEvent
    public static void traceMob(EntityTickEvent.Post event) {
        var mob = event.getEntity();
        if (!Boolean.getBoolean("borderwarp.smokeTest") || !mob.level().isClientSide || mob.getId() != WarpSmokeFixture.walkerId) return;
        if (MOB_TRACE.size() == 20) MOB_TRACE.removeFirst();
        MOB_TRACE.addLast("tick=" + mob.tickCount + " pos=" + mob.position() + " target="
                + new Vec3(mob.lerpTargetX(), mob.lerpTargetY(), mob.lerpTargetZ()) + " codec=" + mob.getPositionCodec().getBase());
    }
    private static Field field(String name) {
        try {
            var field = LevelRenderer.class.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException e) { throw new ExceptionInInitializerError(e); }
    }

    public static void start() {
        index = 0; marked = null; previous = null; previousMob = null;
        BEFORE.clear(); BEFORE_SODIUM_CHUNKS.clear(); arrange();
    }

    private static void arrange() {
        ticks = 0; waiting = false; cooling = false; previousMob = null; mobIdentity = null;
        int[] direction = DIRECTIONS[index];
        var minecraft = Minecraft.getInstance();
        var server = minecraft.getSingleplayerServer();
        var id = minecraft.player.getUUID();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(id);
            player.stopRiding();
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.teleportTo(player.serverLevel(), direction[0] * 125.5, 180, direction[1] * 125.5, -90, 30);
            player.setDeltaMovement(Vec3.ZERO);
            BorderWarp.LOGGER.info("SEAM arrange case={} server={} passenger={}", index, player.position(), player.isPassenger());
            WarpSmokeFixture.walkerX = direction[0] * 128;
            WarpSmokeFixture.walkerZ = direction[1] * 128;
            WarpSmokeFixture.walkerY = 180;
            WarpSmokeFixture.walkerAxisX = direction[0];
            WarpSmokeFixture.walkerAxisZ = direction[1];
        });
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("borderwarp.smokeTest") || index < 0 || finished) return;
        var client = Minecraft.getInstance();
        client.options.keyUp.setDown(false);
        client.player.setDeltaMovement(Vec3.ZERO);
        if (cooling) {
            if (++ticks >= 30) {
                if (++index < DIRECTIONS.length) arrange();
                else finish(client);
            }
            return;
        }
        if (!waiting && ++ticks >= 120) {
            waiting = true; ticks = 0;
            int[] direction = DIRECTIONS[index];
            // 在客户端预测一次真实位移；随后由原版移动包进入服务端主路径。
            // 显示坐标可能已积累周期偏移，不能直接把客户端位置写成固定的 128.5。
            client.player.setPos(client.player.getX() + direction[0] * 3, client.player.getY(),
                    client.player.getZ() + direction[1] * 3);
        } else if (waiting && ++ticks > 400) throw new AssertionError("Seam timeout at case " + index);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!Boolean.getBoolean("borderwarp.smokeTest") || finished
                || ClientTraversalRegression.active()
                || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        var minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.screen != null) return;
        long now = System.nanoTime();
        double gapMs = previousFrame == 0 ? 0 : (now - previousFrame) / 1e6;
        previousFrame = now;
        if (!installed) {
            var handler = WrapPayload.clientHandler;
            WrapPayload.clientHandler = payload -> {
                long start = System.nanoTime();
                handler.accept(payload);
                wrapNanos = System.nanoTime() - start;
                marked = payload;
            };
            installed = true;
        }
        try {
            @SuppressWarnings("unchecked")
            var visible = (java.util.List<SectionRenderDispatcher.RenderSection>) VISIBLE.get(minecraft.levelRenderer);
            boolean sodium = ModList.get().isLoaded("sodium");
            Vec3 position = minecraft.player.position();
            boolean placement = previous != null && previous.distanceTo(position) > 16 && marked == null;
            if (placement) { previousMob = null; mobIdentity = null; }
            if (marked != null && previous != null) {
                var wrap = marked; marked = null;
                int total = 0, retained = 0, chunks = 0;
                for (var entry : BEFORE.entrySet()) {
                    var section = entry.getKey(); var before = entry.getValue();
                    total++;
                    if (section.getOrigin().equals(before.origin) && section.getCompiled() == before.compiled) retained++;
                    if (minecraft.level.getChunkSource().getChunk(before.origin.getX() >> 4, before.origin.getZ() >> 4, false) == before.chunk) chunks++;
                }
                int chunkTotal = total;
                if (sodium && total == 0) {
                    // Sodium owns its meshes; prove loaded chunk identity independently.
                    chunkTotal = BEFORE_SODIUM_CHUNKS.size(); chunks = 0;
                    for (var entry : BEFORE_SODIUM_CHUNKS.entrySet())
                        if (minecraft.level.getChunkSource().getChunk(entry.getKey().x, entry.getKey().z, false) == entry.getValue()) chunks++;
                }
                boolean meshPass = total > 0 ? retained >= total * (index < 0 ? 0.5 : 0.85) : sodium;
                boolean pass = meshPass && chunkTotal > 0 && chunks >= chunkTotal * 0.95 && position.distanceTo(previous) < 8;
                if (index >= 0) {
                    var direction = DIRECTIONS[index];
                    var bounds = Topology.bounds(minecraft.level);
                    pass &= wrap.dx() == -direction[0] * 256 && wrap.dz() == -direction[1] * 256;
                    pass &= Math.abs(bounds.wrapX(position.x) + direction[0] * 127.5) < 1
                            && Math.abs(bounds.wrapZ(position.z) + direction[1] * 127.5) < 1;
                    scripted++;
                    maxWrapMs = Math.max(maxWrapMs, wrapNanos / 1e6);
                    maxGapMs = Math.max(maxGapMs, gapMs);
                    pass &= gapMs < 100 && wrapNanos < 5_000_000;
                }
                if (!pass) failures++;
                crossings++;
                BorderWarp.LOGGER.info("SEAM {}: meshes={}/{}, meshCheck={}, sameChunks={}/{}, playerStep={}, offset={}, handlerMs={}, frameMs={}, case={}",
                        pass ? "PASS" : "FAIL", retained, total, sodium && total == 0 ? "SKIP(Sodium)" : "vanilla",
                        chunks, chunkTotal, position.distanceTo(previous), ClientView.offset(), wrapNanos / 1e6, gapMs, index);
                if (Boolean.getBoolean("borderwarp.seamScreenshots"))
                    Screenshot.grab(minecraft.gameDirectory, "continuous-seam-" + crossings + ".png", minecraft.getMainRenderTarget(), message -> {});
                if (index >= 0) { waiting = false; cooling = true; ticks = 0; }
            }
            checkMob(minecraft, placement, gapMs);
            BEFORE.clear();
            BEFORE_SODIUM_CHUNKS.clear();
            if (sodium) {
                var center = minecraft.player.chunkPosition();
                int radius = Math.min(4, minecraft.options.getEffectiveRenderDistance());
                for (int x = center.x - radius; x <= center.x + radius; x++)
                    for (int z = center.z - radius; z <= center.z + radius; z++) {
                        var chunk = minecraft.level.getChunkSource().getChunk(x, z, false);
                        if (chunk != null) BEFORE_SODIUM_CHUNKS.put(new ChunkPos(x, z), chunk);
                    }
            }
            for (var section : new ArrayList<>(visible)) {
                if (section.getCompiled().hasNoRenderableLayers()) continue;
                var origin = section.getOrigin().immutable();
                BEFORE.put(section, new Snapshot(origin, section.getCompiled(), minecraft.level.getChunkSource().getChunk(origin.getX() >> 4, origin.getZ() >> 4, false)));
            }
            previous = position;
        } catch (IllegalAccessException e) { throw new AssertionError(e); }
    }

    private static void checkMob(Minecraft minecraft, boolean placement, double gapMs) {
        // 布置场景使用合法传送，附近实体可能正常卸载/重建。只在这类大位移后等待稳定。
        // 真正跨缝时客户端位置连续，因此不会进入此等待，也不能掩盖跨缝实体身份变化。
        if (placement) mobWarmupUntilTick = minecraft.player.tickCount + 40;
        Entity mob = minecraft.level.getEntity(WarpSmokeFixture.walkerId);
        if (placement || minecraft.player.tickCount < mobWarmupUntilTick || mob == null
                || mob.distanceTo(minecraft.player) > 32 || (index >= 0 && !waiting && !cooling)) {
            previousMob = null; mobIdentity = null; return;
        }
        if (previousMob != null) {
            double step = mob.position().distanceTo(previousMob);
            maxMobStep = Math.max(maxMobStep, step);
            // A render frame may process several catch-up ticks. Budget actual simulation
            // time too, while retaining the target, history and identity checks below.
            double elapsedTicks = Math.max(gapMs / 50, mob.tickCount - previousMobTick);
            double allowedStep = Math.max(1.5, elapsedTicks * 0.6 + 1);
            if (step > allowedStep || mob != mobIdentity || Math.abs(mob.lerpTargetX() - mob.getX()) > 8
                    || Math.abs(mob.lerpTargetZ() - mob.getZ()) > 8 || Math.abs(mob.xOld - mob.getX()) > 8 || Math.abs(mob.zOld - mob.getZ()) > 8) {
                failures++;
                BorderWarp.LOGGER.error("MOB FAIL: step={}, sameEntity={}, position={}, target=({}, {}), old=({}, {})",
                        step, mob == mobIdentity, mob.position(), mob.lerpTargetX(), mob.lerpTargetZ(), mob.xOld, mob.zOld);
                BorderWarp.LOGGER.error("MOB TRACE: frameMs={}, ticks={} -> {}, previous={}, trace={}", gapMs, previousMobTick, mob.tickCount, previousMob, MOB_TRACE);
            }
            mobSamples++;
        }
        previousMob = mob.position(); mobIdentity = mob;
        previousMobTick = mob.tickCount;
    }

    private static void finish(Minecraft minecraft) {
        finished = true;
        BorderWarp.LOGGER.info("SEAM {}: crossings={}, scripted={}, mobSamples={}, maxHandlerMs={}, maxFrameMs={}, maxMobStep={}, failures={}",
                failures == 0 ? "PASS" : "FAIL", crossings, scripted, mobSamples, maxWrapMs, maxGapMs, maxMobStep, failures);
        if (failures != 0 || scripted != DIRECTIONS.length || mobSamples < 100)
            throw new AssertionError("Continuous seam regression failed");
        minecraft.stop();
    }
}
