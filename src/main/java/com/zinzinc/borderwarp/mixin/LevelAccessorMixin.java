package com.zinzinc.borderwarp.mixin;

import com.zinzinc.borderwarp.Topology;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import com.zinzinc.borderwarp.world.WrapBounds;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LevelAccessor.class)
public interface LevelAccessorMixin {
    @ModifyVariable(method = {
            "createTick(Lnet/minecraft/core/BlockPos;Ljava/lang/Object;I)Lnet/minecraft/world/ticks/ScheduledTick;",
            "createTick(Lnet/minecraft/core/BlockPos;Ljava/lang/Object;ILnet/minecraft/world/ticks/TickPriority;)Lnet/minecraft/world/ticks/ScheduledTick;"
    }, at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private BlockPos borderwarp$scheduledPosition(BlockPos pos) {
        return (Object) this instanceof Level level && !level.isClientSide ? Topology.canonical(level, pos) : pos;
    }

    @ModifyVariable(method = "hasChunk", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int borderwarp$loadedX(int x, @Local(argsOnly = true, ordinal = 1) int z) {
        WrapBounds bounds = (Object) this instanceof Level level && !level.isClientSide ? Topology.chunkBounds(level, x, z) : null;
        return bounds == null ? x : bounds.chunkX(x);
    }

    @ModifyVariable(method = "hasChunk", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private int borderwarp$loadedZ(int z, @Local(argsOnly = true, ordinal = 0) int x) {
        WrapBounds bounds = (Object) this instanceof Level level && !level.isClientSide ? Topology.chunkBounds(level, x, z) : null;
        return bounds == null ? z : bounds.chunkZ(z);
    }
}
