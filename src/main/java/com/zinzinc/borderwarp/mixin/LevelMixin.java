package com.zinzinc.borderwarp.mixin;

import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.world.WrapBounds;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Level.class)
public abstract class LevelMixin {
    @ModifyVariable(method = {"getBlockState", "getFluidState", "getBlockEntity", "removeBlockEntity", "isLoaded",
            "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z"},
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private BlockPos borderwarp$blockPosition(BlockPos pos) {
        Level level = (Level) (Object) this;
        return level.isClientSide ? pos : Topology.canonical(level, pos);
    }

    @ModifyVariable(method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int borderwarp$chunkX(int x, @Local(argsOnly = true, ordinal = 1) int z) {
        Level level = (Level) (Object) this;
        WrapBounds bounds = level.isClientSide ? null : Topology.chunkBounds(level, x, z);
        return bounds == null ? x : bounds.chunkX(x);
    }

    @ModifyVariable(method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
            at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private int borderwarp$chunkZ(int z, @Local(argsOnly = true, ordinal = 0) int x) {
        Level level = (Level) (Object) this;
        WrapBounds bounds = level.isClientSide ? null : Topology.chunkBounds(level, x, z);
        return bounds == null ? z : bounds.chunkZ(z);
    }
}
