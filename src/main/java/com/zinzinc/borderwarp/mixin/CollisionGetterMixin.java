package com.zinzinc.borderwarp.mixin;

import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.world.WrappedCollisionView;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(CollisionGetter.class)
public interface CollisionGetterMixin {
    @Inject(method = "getBlockCollisions", at = @At("HEAD"), cancellable = true)
    default void borderwarp$blockImages(Entity entity, AABB box, CallbackInfoReturnable<Iterable<VoxelShape>> cir) {
        CollisionGetter getter = (CollisionGetter) this;
        var level = WrappedCollisionView.level(getter);
        if (level == null || level.isClientSide) return; // 客户端直接使用已发送的区块映像。
        var bounds = Topology.bounds(level);
        if (bounds == null || (box.minX >= bounds.minX() + 1 && box.maxX < bounds.maxX() - 1
                && box.minZ >= bounds.minZ() + 1 && box.maxZ < bounds.maxZ() - 1)) return;
        var view = new WrappedCollisionView(getter, level, bounds);
        // 一次遍历同时读正常区域和对侧区域。形状在原查询坐标出现，不能直接合并远处的形状。
        // 不调用 getCollisions / getEntityCollisions，也不递归调用自身。
        cir.setReturnValue(() -> new BlockCollisions<>(view, entity, box, false, (pos, shape) -> shape));
    }
}
