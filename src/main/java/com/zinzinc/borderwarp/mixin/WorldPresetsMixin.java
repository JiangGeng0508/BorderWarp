package com.zinzinc.borderwarp.mixin;

import com.zinzinc.borderwarp.BorderWarp;
import com.zinzinc.borderwarp.world.WrappedChunkGenerator;
import java.util.Optional;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WorldPresets.class)
public abstract class WorldPresetsMixin {
    // The Re-Create screen would otherwise label every noise-based world as the default preset.
    @Inject(method = "fromSettings", at = @At("HEAD"), cancellable = true)
    private static void borderwarp$recognizeWrappedWorld(WorldDimensions dimensions,
                                                         CallbackInfoReturnable<Optional<ResourceKey<WorldPreset>>> cir) {
        if (dimensions.overworld() instanceof WrappedChunkGenerator) cir.setReturnValue(Optional.of(BorderWarp.WRAPPED_WORLD));
    }
}
