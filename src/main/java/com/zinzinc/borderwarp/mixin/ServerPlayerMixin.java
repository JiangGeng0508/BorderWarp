package com.zinzinc.borderwarp.mixin;

import com.zinzinc.borderwarp.Topology;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** 共享的位置写入钩子在 EntityPositionMixin；玩家自身的统计也必须使用最短位移。 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {
    @ModifyVariable(method = "checkMovementStatistics(DDD)V", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private double borderwarp$movementX(double dx) {
        var bounds = Topology.bounds(((ServerPlayer) (Object) this).level());
        return bounds == null ? dx : bounds.deltaX(dx);
    }

    @ModifyVariable(method = "checkMovementStatistics(DDD)V", at = @At("HEAD"), argsOnly = true, ordinal = 2)
    private double borderwarp$movementZ(double dz) {
        var bounds = Topology.bounds(((ServerPlayer) (Object) this).level());
        return bounds == null ? dz : bounds.deltaZ(dz);
    }
}
