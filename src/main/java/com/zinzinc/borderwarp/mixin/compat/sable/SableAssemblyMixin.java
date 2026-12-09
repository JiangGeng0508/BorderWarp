package com.zinzinc.borderwarp.mixin.compat.sable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.zinzinc.borderwarp.Topology;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.api.SubLevelAssemblyHelper", remap = false)
public abstract class SableAssemblyMixin {
    // Preserve the continuous coordinates used by the assembly transform. Use canonical
    // positions for direct chunk writes and updates to the terrain they modify.
    @WrapOperation(method = "moveBlocks", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/LevelChunk;setBlockState(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;"))
    private static BlockState borderwarp$writeBlock(LevelChunk chunk, BlockPos pos, BlockState state, boolean moving,
                                                    Operation<BlockState> original) {
        return original.call(chunk, Topology.canonical(chunk.getLevel(), pos), state, moving);
    }

    @WrapOperation(method = "moveBlocks", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;onBlockStateChange(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;)V"))
    private static void borderwarp$stateChanged(ServerLevel level, BlockPos pos, BlockState before, BlockState after,
                                                Operation<Void> original) {
        original.call(level, Topology.canonical(level, pos), before, after);
    }

    @WrapOperation(method = "moveBlocks", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;sendBlockUpdated(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;I)V"))
    private static void borderwarp$blockUpdated(ServerLevel level, BlockPos pos, BlockState before, BlockState after,
                                                int flags, Operation<Void> original) {
        original.call(level, Topology.canonical(level, pos), before, after, flags);
    }

    @ModifyVariable(method = "markAndNotifyBlock", at = @At("HEAD"), argsOnly = true)
    private static BlockPos borderwarp$notifyPosition(BlockPos pos, Level level) {
        return level.isClientSide ? pos : Topology.canonical(level, pos);
    }
}
