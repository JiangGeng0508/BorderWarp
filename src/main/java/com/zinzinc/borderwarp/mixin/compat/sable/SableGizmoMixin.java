package com.zinzinc.borderwarp.mixin.compat.sable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.compat.SableCoordinates;
import com.zinzinc.borderwarp.compat.SableWorldAccess;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.network.packets.tcp.ServerboundGizmoMoveSubLevelPacket", remap = false)
public abstract class SableGizmoMixin {
    @WrapOperation(method = "handle", at = @At(value = "INVOKE",
            target = "Ldev/ryanhcode/sable/api/physics/PhysicsPipeline;teleport(Ldev/ryanhcode/sable/api/physics/PhysicsPipelineBody;Lorg/joml/Vector3dc;Lorg/joml/Quaterniondc;)V"))
    private void borderwarp$gizmoWorldTarget(@Coerce Object pipeline, @Coerce Object body, Vector3dc pos, Quaterniondc rotation, Operation<Void> original) {
        var bounds = SableCoordinates.available() ? Topology.bounds(SableWorldAccess.level(body)) : null;
        Vector3dc target = pos;
        if (bounds != null) {
            var reference = SableWorldAccess.position(SableWorldAccess.pose(body));
            target = new Vector3d(bounds.nearestX(pos.x(), reference.x), pos.y(), bounds.nearestZ(pos.z(), reference.z));
        }
        original.call(pipeline, body, target, rotation);
    }
}
