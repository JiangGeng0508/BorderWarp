package com.zinzinc.borderwarp.mixin;

import com.zinzinc.borderwarp.Topology;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityDistanceMixin {
    @ModifyVariable(method = "distanceToSqr(DDD)D", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private double borderwarp$distanceX(double x) {
        Entity self = (Entity) (Object) this;
        var bounds = Topology.bounds(self.level());
        return bounds == null ? x : bounds.nearestX(x, self.getX());
    }

    @ModifyVariable(method = "distanceToSqr(DDD)D", at = @At("HEAD"), argsOnly = true, ordinal = 2)
    private double borderwarp$distanceZ(double z) {
        Entity self = (Entity) (Object) this;
        var bounds = Topology.bounds(self.level());
        return bounds == null ? z : bounds.nearestZ(z, self.getZ());
    }

    @ModifyVariable(method = "distanceToSqr(Lnet/minecraft/world/phys/Vec3;)D", at = @At("HEAD"), argsOnly = true)
    private Vec3 borderwarp$distanceVector(Vec3 pos) {
        Entity self = (Entity) (Object) this;
        return Topology.nearest(self.level(), pos, self.position());
    }

    @Inject(method = "distanceTo", at = @At("HEAD"), cancellable = true)
    private void borderwarp$distance(Entity other, CallbackInfoReturnable<Float> cir) {
        Entity self = (Entity) (Object) this;
        if (Topology.bounds(self.level()) != null) cir.setReturnValue((float) Math.sqrt(self.distanceToSqr(other)));
    }
}
