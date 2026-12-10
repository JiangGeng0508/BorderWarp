package com.zinzinc.borderwarp;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;

/** 服务端拓扑配置；客户端使用 TopologyPayload 快照，不能读取集成服务器的静态配置。 */
public final class BoundaryConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
    public static final ModConfigSpec.IntValue BOUNDARY_HALF_SIZE = BUILDER
            .comment("正方形半边长，默认 10000 格。范围为 [-H,H)，Y 不变。",
                    "必须为 16 的倍数，至少 128；不满足时拒绝启动，不静默舍入。")
            .worldRestart().defineInRange("boundaryHalfSize", 10000, 128, 29_000_000);
    public static final ModConfigSpec.BooleanValue ENABLE_CHUNK_WRAPPING = BUILDER
            .comment("仅对创建时选择“环绕世界”的存档生效。控制区块发送、逻辑坐标、碰撞和寻路视图的环绕。")
            .worldRestart().define("enableChunkWrapping", true);
    public static final ModConfigSpec.ConfigValue<List<? extends String>> DIMENSIONS = BUILDER
            .comment("应用环绕的维度。").worldRestart()
            .defineListAllowEmpty("dimensions", List.of("minecraft:overworld"),
                    () -> "minecraft:overworld",
                    value -> value instanceof String s && ResourceLocation.tryParse(s) != null);
    public static final ModConfigSpec.IntValue CHUNKS_PER_TICK = BUILDER
            .comment("每玩家每刻最多准备和发送的镜像区块数。")
            .defineInRange("chunksPerTick", 8, 1, 64);
    public static final ModConfigSpec.IntValue REFRESH_TICKS = BUILDER
            .comment("镜像快照刷新周期；方块变更也会标记脏区块。")
            .defineInRange("refreshTicks", 100, 20, 1200);
    public static final ModConfigSpec SPEC = BUILDER.build();

    private BoundaryConfig() {}
}
