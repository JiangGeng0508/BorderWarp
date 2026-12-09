package com.zinzinc.borderwarp.mixin.compat.sable;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.zinzinc.borderwarp.Topology;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.util.LevelAccelerator", remap = false)
public abstract class SableLevelAcceleratorMixin {
    @Shadow @Final private Level level;

    @WrapMethod(method = "getChunk(II)Lnet/minecraft/world/level/chunk/LevelChunk;")
    private LevelChunk borderwarp$canonicalChunk(int x, int z, Operation<LevelChunk> original) {
        // Sable tries the visible chunk holder before falling back to Level.getChunk.
        var bounds = level.isClientSide ? null : Topology.chunkBounds(level, x, z);
        if (bounds == null) return original.call(x, z);
        return original.call(bounds.chunkX(x), bounds.chunkZ(z));
    }

    @ModifyVariable(method = "setBlockFast", at = @At("HEAD"), argsOnly = true)
    private BlockPos borderwarp$canonicalWrite(BlockPos pos) {
        return level.isClientSide ? pos : Topology.canonical(level, pos);
    }
}
