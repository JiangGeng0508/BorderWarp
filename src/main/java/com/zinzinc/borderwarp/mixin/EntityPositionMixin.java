package com.zinzinc.borderwarp.mixin;

import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.world.MovementFrames;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class EntityPositionMixin {
    @Inject(method = "onAddedToLevel", at = @At("TAIL"))
    private void borderwarp$normalizeLoadedEntity(CallbackInfo ci) {
        Entity entity = (Entity) (Object) this;
        if (!(entity.level() instanceof ServerLevel)) return;
        var bounds = Topology.bounds(entity.level());
        if (bounds != null && Double.isFinite(entity.getX()) && Double.isFinite(entity.getZ())
                && !bounds.contains(entity.getX(), entity.getZ())) {
            // 区块反序列化/生成实体流可绕过 ServerLevel.addEntity；此时生成检查已经完成。
            entity.setPos(bounds.wrapX(entity.getX()), entity.getY(), bounds.wrapZ(entity.getZ()));
            entity.setOldPosAndRot();
        }
    }

    // 1.21.1 官方映射：ServerPlayer 继承 Entity.setPosRaw，不能向子类注入不存在的方法。
    @Inject(method = "setPosRaw(DDD)V", at = @At("HEAD"), cancellable = true)
    private void borderwarp$canonicalPosition(double x, double y, double z, CallbackInfo ci) {
        Entity entity = (Entity) (Object) this;
        // 生成器在临时生物上执行生成条件查询，其坐标必须留在 WorldGenRegion 的邻居数组内。
        // 尚未加入世界的普通实体由 ServerLevelMixin 在正式注册时归一。
        if (!(entity.level() instanceof ServerLevel) || !entity.isAddedToLevel()) return;
        var bounds = Topology.bounds(entity.level());
        if (bounds == null || !Double.isFinite(x) || !Double.isFinite(z) || bounds.contains(x, z)) return;
        // floor 模运算支持单次跨过多个周期；X/Z 分别归一，自然覆盖四角，Y 原样保留。
        double wrappedX = bounds.wrapX(x), wrappedZ = bounds.wrapZ(z);
        int dx = (int) Math.rint(wrappedX - x), dz = (int) Math.rint(wrappedZ - z);
        entity.setPosRaw(wrappedX, y, wrappedZ); // 已在边界内，递归调用立即走原版，无须线程全局锁。
        // 同一移动包可能重复写入一个视图位置，最近映像运算避免历史坐标重复平移。
        entity.xo = bounds.nearestX(entity.xo, wrappedX);
        entity.xOld = bounds.nearestX(entity.xOld, wrappedX);
        entity.zo = bounds.nearestZ(entity.zo, wrappedZ);
        entity.zOld = bounds.nearestZ(entity.zOld, wrappedZ);
        MovementFrames.positionWrapped(entity, dx, dz);
        ci.cancel();
    }
}
