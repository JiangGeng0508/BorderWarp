package com.zinzinc.borderwarp.world;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

/** The generator ID persists the wrapped preset selection in level.dat. Terrain generation is vanilla. */
public final class WrappedChunkGenerator extends NoiseBasedChunkGenerator {
    public static final MapCodec<WrappedChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            BiomeSource.CODEC.fieldOf("biome_source").forGetter(WrappedChunkGenerator::getBiomeSource),
            NoiseGeneratorSettings.CODEC.fieldOf("settings").forGetter(WrappedChunkGenerator::generatorSettings)
    ).apply(instance, instance.stable(WrappedChunkGenerator::new)));

    private WrappedChunkGenerator(BiomeSource biomes, Holder<NoiseGeneratorSettings> settings) {
        super(biomes, settings);
    }

    @Override
    protected MapCodec<WrappedChunkGenerator> codec() {
        return CODEC;
    }
}
