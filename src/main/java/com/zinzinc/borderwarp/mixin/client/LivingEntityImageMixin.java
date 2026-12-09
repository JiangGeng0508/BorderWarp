package com.zinzinc.borderwarp.mixin.client;

import com.zinzinc.borderwarp.client.EntityImageAccess;
import com.zinzinc.borderwarp.Topology;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class LivingEntityImageMixin implements EntityImageAccess {
    @Shadow protected double lerpX;
    @Shadow protected double lerpZ;

    // Sable replaces the packet listener's lerpTo call without invoking the next wrapper.
    // Project the stored target here so every caller uses the entity's continuous frame.
    @Inject(method = "lerpTo", at = @At("TAIL"))
    private void borderwarp$continuousTarget(double x, double y, double z, float yaw, float pitch, int steps, CallbackInfo ci) {
        var entity = (LivingEntity) (Object) this;
        if (!entity.level().isClientSide) return;
        var bounds = Topology.bounds(entity.level());
        if (bounds == null) return;
        lerpX = bounds.nearestX(lerpX, entity.getX());
        lerpZ = bounds.nearestZ(lerpZ, entity.getZ());
    }

    @Override public void borderwarp$shiftInterpolation(double dx, double dz) { lerpX += dx; lerpZ += dz; }
}
