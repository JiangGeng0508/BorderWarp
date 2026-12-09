package com.zinzinc.borderwarp.world;

import com.zinzinc.borderwarp.Topology;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/** 只改变方块读取的坐标视图，VoxelShape 仍由 BlockCollisions 放置在查询的映像坐标。 */
public final class WrappedCollisionView implements CollisionGetter {
    private final CollisionGetter delegate;
    private final Level level;
    private final WrapBounds bounds;

    public WrappedCollisionView(CollisionGetter delegate, Level level, WrapBounds bounds) {
        this.delegate = delegate;
        this.level = level;
        this.bounds = bounds;
    }

    @Nullable public static Level level(CollisionGetter getter) {
        if (getter instanceof Level level) return level;
        return getter instanceof WrapRegionAccess region ? region.borderwarp$level() : null;
    }

    @Override public WorldBorder getWorldBorder() { return delegate.getWorldBorder(); }
    @Override public int getHeight() { return delegate.getHeight(); }
    @Override public int getMinBuildHeight() { return delegate.getMinBuildHeight(); }
    @Override public BlockState getBlockState(BlockPos pos) { return level.getBlockState(Topology.canonical(level, pos)); }
    @Override public FluidState getFluidState(BlockPos pos) { return level.getFluidState(Topology.canonical(level, pos)); }
    @Nullable @Override public BlockEntity getBlockEntity(BlockPos pos) { return level.getBlockEntity(Topology.canonical(level, pos)); }

    @Nullable @Override public BlockGetter getChunkForCollisions(int x, int z) {
        if (Topology.chunkBounds(level, x, z) == null) return delegate.getChunkForCollisions(x, z);
        // H 是区块对齐的，源区块与映像的局部 x/z 坐标相同；不复制、不修改 ChunkAccess。
        if (delegate instanceof WrapRegionAccess) {
            // 寻路区域的数组仍以映像索引，不能把归一坐标重新传回该数组索引。
            return level.getChunk(bounds.chunkX(x), bounds.chunkZ(z), ChunkStatus.FULL, true);
        }
        return delegate.getChunkForCollisions(bounds.chunkX(x), bounds.chunkZ(z));
    }

    @Override public List<VoxelShape> getEntityCollisions(@Nullable Entity entity, AABB box) {
        return delegate.getEntityCollisions(entity, box);
    }
}
