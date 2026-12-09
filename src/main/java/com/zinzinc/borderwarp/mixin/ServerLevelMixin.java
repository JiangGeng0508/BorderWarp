package com.zinzinc.borderwarp.mixin;

import com.zinzinc.borderwarp.Topology;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin {
    @Unique private void borderwarp$normalizeJoining(Entity entity) {
        var bounds = Topology.bounds((ServerLevel) (Object) this, entity.getX(), entity.getZ());
        if (bounds != null && Double.isFinite(entity.getX()) && Double.isFinite(entity.getZ())
                && !bounds.contains(entity.getX(), entity.getZ())) {
            // 注册前归一，避免先把实体放进越界的空间索引再搬回。不是实体传送。
            entity.setPos(bounds.wrapX(entity.getX()), entity.getY(), bounds.wrapZ(entity.getZ()));
            entity.setOldPosAndRot();
        }
    }

    @Inject(method = "addEntity", at = @At("HEAD"))
    private void borderwarp$joiningEntity(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        borderwarp$normalizeJoining(entity);
    }

    @Inject(method = "addPlayer", at = @At("HEAD"))
    private void borderwarp$joiningPlayer(ServerPlayer player, CallbackInfo ci) {
        borderwarp$normalizeJoining(player);
    }
}
