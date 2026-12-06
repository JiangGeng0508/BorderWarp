package com.zinzinc.borderwarp.test;

import com.zinzinc.borderwarp.BorderWarp;
import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.client.ClientView;
import com.zinzinc.borderwarp.network.WrapPayload;
import com.zinzinc.borderwarp.world.WarpServer;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Exercise real packets, continuous chunk identities, frame intervals, and a mob crossing both seams. */
@EventBusSubscriber(modid = "borderwarp", value = Dist.CLIENT)
public final class ClientSeamRegression {
    private static final int[][] DIRECTIONS = {{1,0}, {-1,0}, {0,1}, {0,-1}, {1,1}, {-1,-1}, {1,-1}, {-1,1}, {1,0}, {-1,0}};
    private static final Map<SectionRenderDispatcher.RenderSection, Snapshot> BEFORE = new IdentityHashMap<>();
    private record Snapshot(BlockPos origin, SectionRenderDispatcher.CompiledSection compiled, LevelChunk chunk) {}
    private static int index = -1, ticks, failures, crossings, scripted, mobSamples;
    private static boolean waiting, finished, installed, cooling;
    private static WrapPayload marked;
    private static Vec3 previous, previousMob;
    private static Entity mobIdentity;
    private static long previousFrame, wrapNanos;
    private static double maxWrapMs, maxGapMs, maxMobStep;
    private static final Field VISIBLE = field("visibleSections");

    private static Field field(String name) {
        try {
            var field = LevelRenderer.class.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException e) { throw new ExceptionInInitializerError(e); }
    }

    public static void start() { index = 0; arrange(); }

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
            var minecraft = Minecraft.getInstance();
            var server = minecraft.getSingleplayerServer();
            var id = minecraft.player.getUUID();
            int[] direction = DIRECTIONS[index];
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(id);
                BorderWarp.LOGGER.info("SEAM trigger case={} server={} passenger={}", index, player.position(), player.isPassenger());
                player.setPos(direction[0] * 128.5, player.getY(), direction[1] * 128.5);
                WarpServer.wrapEntity(player);
            });
        } else if (waiting && ++ticks > 400) throw new AssertionError("Seam timeout at case " + index);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!Boolean.getBoolean("borderwarp.smokeTest") || finished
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
                boolean pass = total > 0 && retained >= total * (index < 0 ? 0.5 : 0.85) && chunks >= total * 0.95 && position.distanceTo(previous) < 8;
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
                BorderWarp.LOGGER.info("SEAM {}: meshes={}/{}, sameChunks={}/{}, playerStep={}, offset={}, handlerMs={}, frameMs={}, case={}",
                        pass ? "PASS" : "FAIL", retained, total, chunks, total, position.distanceTo(previous), ClientView.offset(), wrapNanos / 1e6, gapMs, index);
                if (Boolean.getBoolean("borderwarp.seamScreenshots"))
                    Screenshot.grab(minecraft.gameDirectory, "continuous-seam-" + crossings + ".png", minecraft.getMainRenderTarget(), message -> {});
                if (index >= 0) { waiting = false; cooling = true; ticks = 0; }
            }
            checkMob(minecraft, placement, gapMs);
            BEFORE.clear();
            for (var section : new ArrayList<>(visible)) {
                if (section.getCompiled().hasNoRenderableLayers()) continue;
                var origin = section.getOrigin().immutable();
                BEFORE.put(section, new Snapshot(origin, section.getCompiled(), minecraft.level.getChunkSource().getChunk(origin.getX() >> 4, origin.getZ() >> 4, false)));
            }
            previous = position;
        } catch (IllegalAccessException e) { throw new AssertionError(e); }
    }

    private static void checkMob(Minecraft minecraft, boolean placement, double gapMs) {
        Entity mob = minecraft.level.getEntity(WarpSmokeFixture.walkerId);
        if (placement || mob == null || mob.distanceTo(minecraft.player) > 32 || (index >= 0 && ticks < 40 && !waiting && !cooling)) {
            previousMob = null; mobIdentity = null; return;
        }
        if (previousMob != null) {
            double step = mob.position().distanceTo(previousMob);
            maxMobStep = Math.max(maxMobStep, step);
            double allowedStep = Math.max(1.5, gapMs / 50 * 0.6 + 1);
            if (step > allowedStep || mob != mobIdentity || Math.abs(mob.lerpTargetX() - mob.getX()) > 8
                    || Math.abs(mob.lerpTargetZ() - mob.getZ()) > 8 || Math.abs(mob.xOld - mob.getX()) > 8 || Math.abs(mob.zOld - mob.getZ()) > 8) {
                failures++;
                BorderWarp.LOGGER.error("MOB FAIL: step={}, sameEntity={}, position={}, target=({}, {}), old=({}, {})",
                        step, mob == mobIdentity, mob.position(), mob.lerpTargetX(), mob.lerpTargetZ(), mob.xOld, mob.zOld);
            }
            mobSamples++;
        }
        previousMob = mob.position(); mobIdentity = mob;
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
