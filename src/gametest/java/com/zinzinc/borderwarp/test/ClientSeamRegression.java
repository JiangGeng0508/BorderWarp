package com.zinzinc.borderwarp.test;

import com.zinzinc.borderwarp.BorderWarp;
import com.zinzinc.borderwarp.network.WrapPayload;
import com.zinzinc.borderwarp.world.WarpServer;
import java.lang.reflect.Field;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Real renderer regression: inspect the FIRST rendered frame, rather than waiting for terrain to rebuild. */
@EventBusSubscriber(modid = "borderwarp", value = Dist.CLIENT)
public final class ClientSeamRegression {
    private static final int[][] DIRECTIONS = {{1,0}, {-1,0}, {0,1}, {0,-1}, {1,1}, {-1,-1}, {1,-1}, {-1,1}, {1,0}, {-1,0}};
    private static final Map<SectionRenderDispatcher.RenderSection, Snapshot> BEFORE = new IdentityHashMap<>();
    private record Snapshot(BlockPos origin, SectionRenderDispatcher.CompiledSection compiled) {}
    private static int index = -1, ticks, frames, failures, crossings;
    private static boolean waiting, observing = true, installed;
    private static WrapPayload marked;
    private static Vec3 previous;
    private static final Field VIEW = field("viewArea");

    private static Field field(String name) {
        try {
            var field = LevelRenderer.class.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException e) { throw new ExceptionInInitializerError(e); }
    }

    public static void start() {
        index = 0;
        arrange();
    }

    private static void arrange() {
        ticks = 0; waiting = false;
        int[] direction = DIRECTIONS[index];
        var minecraft = Minecraft.getInstance();
        var id = minecraft.player.getUUID();
        minecraft.getSingleplayerServer().execute(() -> {
            var player = minecraft.getSingleplayerServer().getPlayerList().getPlayer(id);
            player.stopRiding();
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            double x = direction[0] * 125.5, z = direction[1] * 125.5;
            player.teleportTo(player.serverLevel(), x, 180, z, -90, 30);
            player.setDeltaMovement(Vec3.ZERO);
        });
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("borderwarp.smokeTest") || index < 0) return;
        if (!waiting && ++ticks >= 120) {
            waiting = true; ticks = 0;
            var minecraft = Minecraft.getInstance();
            var id = minecraft.player.getUUID();
            int[] direction = DIRECTIONS[index];
            minecraft.getSingleplayerServer().execute(() -> {
                var player = minecraft.getSingleplayerServer().getPlayerList().getPlayer(id);
                // Include a 3-block server correction, reproducing the prediction discrepancy which
                // made the old exact-period test skip its cache replay.
                player.setPos(player.getX() + direction[0] * 3, player.getY(), player.getZ() + direction[1] * 3);
                WarpServer.wrapEntity(player);
            });
        } else if (waiting && ++ticks > 200) {
            throw new AssertionError("Seam regression timed out at case " + index);
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!Boolean.getBoolean("borderwarp.smokeTest") || !observing
                || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        var minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.screen != null) return;
        if (!installed) {
            var handler = WrapPayload.clientHandler;
            WrapPayload.clientHandler = payload -> { marked = payload; handler.accept(payload); };
            installed = true;
        }
        try {
            var view = (ViewArea) VIEW.get(minecraft.levelRenderer);
            if (view == null) return;
            Vec3 position = minecraft.player.position();
            int dx = marked == null ? 0 : marked.dx(), dz = marked == null ? 0 : marked.dz();
            if (marked != null && previous != null) {
                marked = null;
                int total = 0, retained = 0;
                for (var section : view.sections) {
                    var before = BEFORE.get(section);
                    if (before == null || before.compiled.hasNoRenderableLayers()) continue;
                    total++;
                    if (section.getOrigin().equals(before.origin.offset(dx, 0, dz))
                            && section.getCompiled() == before.compiled) retained++;
                }
                boolean pass = total > 0 && retained >= total * 0.75
                        && minecraft.level.getChunkSource().getChunk((int) Math.floor(position.x / 16), (int) Math.floor(position.z / 16), false) != null;
                if (index >= 0) {
                    var direction = DIRECTIONS[index];
                    pass &= dx == -direction[0] * 256 && dz == -direction[1] * 256;
                    pass &= Math.abs(position.x + direction[0] * 127.5) < 1
                            && Math.abs(position.z + direction[1] * 127.5) < 1;
                }
                if (!pass) failures++;
                crossings++; frames = 3;
                BorderWarp.LOGGER.info("SEAM {}: first frame retained {}/{} compiled meshes, shift=({}, {}), case={}",
                        pass ? "PASS" : "FAIL", retained, total, dx, dz, index);
                Screenshot.grab(minecraft.gameDirectory, "seam-first-" + crossings + ".png", minecraft.getMainRenderTarget(), message -> {});
                if (index >= 0) { waiting = false; ticks = -20; }
            }
            if (frames > 0) {
                Screenshot.grab(minecraft.gameDirectory, "seam-" + crossings + "-frame-" + frames-- + ".png",
                        minecraft.getMainRenderTarget(), message -> {});
                if (frames == 0 && index >= 0) {
                    if (++index < DIRECTIONS.length) arrange();
                    else {
                        BorderWarp.LOGGER.info("SEAM {}: completed {} crossings; failures={}", failures == 0 ? "PASS" : "FAIL", crossings, failures);
                        if (failures != 0 || crossings != DIRECTIONS.length + 3)
                            throw new AssertionError("Seam regression: " + failures + " failures, " + crossings + " crossings");
                        observing = false; index = -1; minecraft.stop();
                    }
                }
            }
            BEFORE.clear();
            for (var section : view.sections) BEFORE.put(section, new Snapshot(section.getOrigin().immutable(), section.getCompiled()));
            previous = position;
        } catch (IllegalAccessException e) { throw new AssertionError(e); }
    }
}
