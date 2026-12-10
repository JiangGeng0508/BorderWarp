package com.zinzinc.borderwarp.test;

import com.zinzinc.borderwarp.BorderWarp;
import com.zinzinc.borderwarp.world.WrappedChunkGenerator;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.dedicated.DedicatedServerProperties;
import net.minecraft.tags.WorldPresetTags;
import net.minecraft.world.level.levelgen.WorldGenSettings;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("borderwarp")
@PrefixGameTestTemplate(false)
public final class WorldPresetTests {
    @GameTest(template = "empty")
    public static void wrappedWorldIsASeparateOption(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        var presets = registries.registryOrThrow(Registries.WORLD_PRESET);
        var menu = presets.getTag(WorldPresetTags.NORMAL).orElseThrow();
        helper.assertTrue(menu.get(0).is(WorldPresets.NORMAL), "The default world type must stay first");
        helper.assertTrue(menu.contains(presets.getHolderOrThrow(BorderWarp.WRAPPED_WORLD)), "The wrapped preset must appear in the world type menu");

        var ops = registries.createSerializationContext(NbtOps.INSTANCE);
        for (var preset : List.of(WorldPresets.NORMAL, BorderWarp.WRAPPED_WORLD, WorldPresets.FLAT)) {
            var properties = new Properties();
            if (preset != WorldPresets.NORMAL) properties.setProperty("level-type", preset.location().toString());
            if (preset == WorldPresets.FLAT) properties.setProperty("generator-settings", """
                    {"layers":[{"height":1,"block":"minecraft:bedrock"}],"biome":"minecraft:plains"}
                    """);
            var dimensions = new DedicatedServerProperties(properties).createDimensions(registries);
            var saved = WorldGenSettings.encode(ops, new WorldOptions(42L, true, false), dimensions).getOrThrow();
            var loaded = WorldGenSettings.CODEC.parse(ops, saved).getOrThrow().dimensions();
            helper.assertTrue((loaded.overworld() instanceof WrappedChunkGenerator) == (preset == BorderWarp.WRAPPED_WORLD),
                    "Only an explicitly wrapped save can activate wrapping after reload: " + preset);
            helper.assertTrue(WorldPresets.fromSettings(loaded).equals(Optional.of(preset)),
                    "Re-Create must recover the saved world type: " + preset);
        }
        helper.succeed();
    }
}
