package com.zinzinc.borderwarp.client.compat;

import com.zinzinc.borderwarp.BorderWarp;
import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.world.WrapBounds;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.neoforged.fml.ModList;

/** NeoVoxy 0.2.20 联动。无 Voxy 时不解析其类；不修改用户的 Voxy 配置文件。 */
public final class VoxyCompatibility {
    private static boolean installed;
    private static final ArrayDeque<ChunkPos> BACKFILL = new ArrayDeque<>();
    private static net.minecraft.client.multiplayer.ClientLevel backfillLevel;

    public static void install() {
        installed = ModList.get().isLoaded("voxy");
        if (installed) Topology.onClientUpdate(VoxyCompatibility::topologyChanged);
    }

    public static boolean wrapped() {
        var level = Minecraft.getInstance().level;
        return level != null && Topology.bounds(level) != null;
    }

    public static boolean suspendRealCoordinates() { return !Topology.clientReady() || wrapped(); }

    public static WrapBounds bounds(ResourceLocation dimension) {
        var settings = Topology.client();
        return settings.applies(dimension) ? settings.bounds() : null;
    }

    private static void topologyChanged(Topology.Settings previous, Topology.Settings next) {
        var minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        var dimension = minecraft.level.dimension().location();
        WrapBounds before = previous.applies(dimension) ? previous.bounds() : null;
        WrapBounds after = next.applies(dimension) ? next.bounds() : null;
        try {
            if (!Objects.equals(before, after)) {
                // 初始 Login 创建的引擎可能早于拓扑包。只在拓扑变化时重建 Voxy，自然跨界不重建。
                Access.END.invoke(null);
                Access.START.invoke(null);
                Access.CREATE_RENDERER.invoke(minecraft.levelRenderer);
                BorderWarp.LOGGER.info("BorderWarp NeoVoxy: local view-coordinate LoD enabled for {}, bounds {}. "
                        + "Canonical server LoD, far proxies and background generation are suspended in wrapped dimensions.", dimension, after);
            }
            // 初始拓扑下发前暂缓摄取，补回已经接收的区块，不阻塞等待新区块。
            BACKFILL.clear();
            backfillLevel = minecraft.level;
            if (minecraft.player != null) {
                var center = minecraft.player.chunkPosition();
                int radius = Math.min(32, minecraft.options.getEffectiveRenderDistance() + 1);
                for (int x = center.x - radius; x <= center.x + radius; x++) {
                    for (int z = center.z - radius; z <= center.z + radius; z++) BACKFILL.add(new ChunkPos(x, z));
                }
            }
            Access.FAR_HELLO.invoke(null);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("BorderWarp could not initialize NeoVoxy 0.2.20 compatibility", error);
        }
    }

    public static void tick() {
        if (!installed || BACKFILL.isEmpty()) return;
        var minecraft = Minecraft.getInstance();
        if (minecraft.level != backfillLevel) { clear(); return; }
        // 主线程每刻最多检查 64 个位置、提交 2 个快照，保持原有 Voxy 队列背压。
        int submitted = 0;
        for (int scanned = 0; scanned < 64 && submitted < 2 && !BACKFILL.isEmpty(); scanned++) {
            var pos = BACKFILL.removeFirst();
            var chunk = minecraft.level.getChunkSource().getChunk(pos.x, pos.z, ChunkStatus.FULL, false);
            if (chunk == null) continue;
            try {
                if ((boolean) Access.INGEST.invoke(null, chunk)) submitted++;
                else { BACKFILL.addLast(pos); return; } // 队列背压/用户暂时关闭摄取时，保留重试。
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("BorderWarp could not ingest a NeoVoxy view chunk", error);
            }
        }
    }

    public static void clear() { BACKFILL.clear(); backfillLevel = null; }

    private static final class Access {
        static final Method END, START, CREATE_RENDERER, INGEST, FAR_HELLO;
        static {
            try {
                var session = Class.forName("me.cortex.voxy.client.ClientSessionEvents");
                END = session.getMethod("sessionEnd");
                START = session.getMethod("sessionStart");
                CREATE_RENDERER = Class.forName("me.cortex.voxy.client.core.IGetVoxyRenderSystem").getMethod("voxy$createRenderer");
                INGEST = Class.forName("me.cortex.voxy.common.world.service.VoxelIngestService").getMethod("tryAutoIngestChunk", LevelChunk.class);
                FAR_HELLO = Class.forName("me.cortex.voxy.compat.far.FarEntityClient").getMethod("sendHello");
            } catch (ReflectiveOperationException error) { throw new ExceptionInInitializerError(error); }
        }
    }
    private VoxyCompatibility() {}
}
