package com.zinzinc.borderwarp.mixin;

import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.world.WrapRegionAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PathNavigationRegion.class)
public abstract class PathNavigationRegionMixin implements WrapRegionAccess {
    @Shadow @Final protected Level level;

    @Override public Level borderwarp$level() { return level; }

    @Inject(method = "getChunk(II)Lnet/minecraft/world/level/chunk/ChunkAccess;", at = @At("HEAD"), cancellable = true)
    private void borderwarp$realOppositeChunk(int x, int z, CallbackInfoReturnable<ChunkAccess> cir) {
        var bounds = Topology.chunkBounds(level, x, z);
        if (level.isClientSide || bounds == null || bounds.containsChunk(x, z)) return;
        // 返回对侧真实区块，不能把映像 ChunkPos 填进真实 ChunkAccess，更不能改其位置。
        // 原型选择同步确保 FULL；生产版应提前用受限 ticket 预热 AI 需要的对侧区域。
        cir.setReturnValue(level.getChunk(bounds.chunkX(x), bounds.chunkZ(z), ChunkStatus.FULL, true));
    }

    @Redirect(method = "getBlockEntity", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/ChunkAccess;getBlockEntity(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/entity/BlockEntity;"))
    private BlockEntity borderwarp$blockEntity(ChunkAccess chunk, BlockPos pos) {
        // 方块实体的 map 使用完整 BlockPos，不能像方块状态那样依赖 & 15。
        return chunk.getBlockEntity(level.isClientSide ? pos : Topology.canonical(level, pos));
    }
}
