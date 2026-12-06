package com.zinzinc.borderwarp;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class Config {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
    public static final ModConfigSpec.BooleanValue ENABLED = BUILDER
            .comment("Enable horizontal world wrapping. Restart the world after changing topology.")
            .worldRestart().define("enabled", true);
    public static final ModConfigSpec.ConfigValue<List<? extends String>> DIMENSIONS = BUILDER
            .comment("Dimensions to wrap. Other dimensions retain their normal behavior.")
            .worldRestart().defineListAllowEmpty("dimensions", List.of("minecraft:overworld"),
                    () -> "minecraft:overworld", value -> value instanceof String s && ResourceLocation.tryParse(s) != null);
    public static final ModConfigSpec.IntValue MIN_X = boundary("minX", -2048);
    public static final ModConfigSpec.IntValue MAX_X = boundary("maxX", 2048);
    public static final ModConfigSpec.IntValue MIN_Z = boundary("minZ", -2048);
    public static final ModConfigSpec.IntValue MAX_Z = boundary("maxZ", 2048);
    public static final ModConfigSpec.IntValue CHUNKS_PER_TICK = BUILDER
            .comment("Maximum mirror chunk loads AND full chunk packets per player per tick.")
            .defineInRange("chunksPerTick", 8, 1, 64);
    public static final ModConfigSpec.IntValue REFRESH_TICKS = BUILDER
            .comment("Mirror snapshot refresh interval, including block entities and lighting. Block edits also mark mirrors dirty.")
            .defineInRange("refreshTicks", 100, 20, 1200);
    public static final ModConfigSpec SPEC = BUILDER.build();

    private static ModConfigSpec.IntValue boundary(String name, int value) {
        return BUILDER.comment("Block coordinate, must be a multiple of 16. Minimum inclusive; maximum exclusive.",
                        "Each axis must span at least 256 blocks. Values apply after a world restart.")
                .worldRestart().defineInRange(name, value, -29_000_000, 29_000_000);
    }

    private Config() {}
}
