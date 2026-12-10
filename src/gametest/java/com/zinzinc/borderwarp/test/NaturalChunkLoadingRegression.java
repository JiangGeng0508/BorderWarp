package com.zinzinc.borderwarp.test;

import com.zinzinc.borderwarp.BorderWarp;
import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.client.ClientView;
import com.zinzinc.borderwarp.world.ViewOffset;
import java.nio.file.Files;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Ordinary world boot: no platform, teleport, preloaded chunks, or disabled natural spawning. */
@EventBusSubscriber(modid = "borderwarp", value = Dist.CLIENT)
public final class NaturalChunkLoadingRegression {
    private static volatile long serverTicks, lastServerTick;
    private static int clientTicks;
    private static long started;
    private static ViewOffset flightStartOffset;
    private static boolean crossed;
    private static volatile boolean completed;

    public static void startWatchdog(Minecraft client) {
        var watchdog = new Thread(() -> {
            long boot = System.nanoTime();
            while (!completed) {
                try { Thread.sleep(1000); } catch (InterruptedException e) { return; }
                long heartbeat = lastServerTick == 0 ? boot : lastServerTick;
                if (System.nanoTime() - heartbeat > (lastServerTick == 0 ? 60L : 15L) * 1_000_000_000L) {
                    BorderWarp.LOGGER.error("NATURAL CHUNKS FAIL: server stalled after {} ticks", serverTicks);
                    try { dumpThreads(client); }
                    finally { Runtime.getRuntime().halt(2); }
                }
            }
        }, "Natural chunk regression watchdog");
        watchdog.setDaemon(true); watchdog.start();
    }

    private static void dumpThreads(Minecraft client) {
        var dump = new StringBuilder("Server stopped ticking after " + serverTicks + " ticks\n");
        Thread.getAllStackTraces().forEach((thread, stack) -> {
            dump.append('\n').append(thread.getName()).append(" ").append(thread.getState()).append('\n');
            for (var frame : stack) dump.append("    at ").append(frame).append('\n');
        });
        try { Files.writeString(client.gameDirectory.toPath().resolve("server-stall-threads.txt"), dump); }
        catch (java.io.IOException e) { throw new AssertionError(e); }
    }

    @SubscribeEvent
    public static void serverTick(ServerTickEvent.Post event) {
        if (!Boolean.getBoolean("borderwarp.naturalChunkTest")) return;
        serverTicks++;
        lastServerTick = System.nanoTime();
    }

    public static void tick(Minecraft client) {
        if (completed) return;
        if (started == 0) started = System.nanoTime();
        if (clientTicks++ % 100 == 0) BorderWarp.LOGGER.info("NATURAL CHUNKS: clientTicks={}, serverTicks={}, player={}, offset={}",
                clientTicks, serverTicks, client.player == null ? null : client.player.position(), ClientView.offset());
        long heartbeat = lastServerTick == 0 ? started : lastServerTick;
        if ((System.nanoTime() - heartbeat) > 15_000_000_000L) {
            dumpThreads(client);
            throw new AssertionError("Server stopped ticking: " + serverTicks + " ticks; see server-stall-threads.txt");
        }
        if (client.level == null || client.player == null || client.screen != null || !Topology.clientReady()) return;
        if (Topology.bounds(client.level) == null)
            throw new AssertionError("Crossing a seam requires a Wrapped World save with wrapping enabled in the overworld");
        if (serverTicks > 200 && flightStartOffset == null) {
            flightStartOffset = ClientView.offset();
            var id = client.player.getUUID();
            client.getSingleplayerServer().execute(() -> {
                var player = client.getSingleplayerServer().getPlayerList().getPlayer(id);
                player.getAbilities().flying = true;
                player.onUpdateAbilities();
            });
        }
        if (flightStartOffset != null) {
            crossed |= !ClientView.offset().equals(flightStartOffset);
            if (serverTicks < 1400) {
                client.player.setYRot(-45); client.player.setXRot(-15);
                client.options.keyUp.setDown(true);
                client.options.keyJump.setDown(client.player.getY() < 160);
            }
        }
        if (serverTicks >= 1400) {
            client.options.keyUp.setDown(false); client.options.keyJump.setDown(false);
            if (serverTicks < 1460) return;
            if (!crossed) throw new AssertionError("NATURAL CHUNKS FAIL: flight did not cross a seam");
            var missing = ClientChunkLoadingRegression.missing(client);
            if (!missing.isEmpty()) {
                if (serverTicks > 1800) throw new AssertionError("Natural world missing chunks: " + missing);
                return;
            }
            completed = true;
            Screenshot.grab(client.gameDirectory, "natural-chunks.png", client.getMainRenderTarget(), message -> {});
            BorderWarp.LOGGER.info("NATURAL CHUNKS COMPLETE PASS: missing=[], serverTicks={}, player={}, offset={}",
                    serverTicks, client.player.position(), ClientView.offset());
            client.stop();
        }
    }

    private NaturalChunkLoadingRegression() {}
}
