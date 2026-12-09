package com.zinzinc.borderwarp.mixin.compat.sable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.zinzinc.borderwarp.Topology;
import net.minecraft.world.entity.player.Player;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.sublevel.system.SubLevelTrackingSystem", remap = false)
public abstract class SableTrackingMixin {
    @WrapOperation(method = "shouldLoad", at = @At(value = "INVOKE", target = "Lorg/joml/Vector3dc;distanceSquared(DDD)D"))
    private double borderwarp$trackingDistance(Vector3dc pos, double x, double y, double z, Operation<Double> original, Player player, Vector3dc ignored) {
        var bounds = Topology.bounds(player.level());
        if (bounds == null) return original.call(pos, x, y, z);
        return pos.distanceSquared(bounds.nearestX(x, pos.x()), y, bounds.nearestZ(z, pos.z()));
    }
}
