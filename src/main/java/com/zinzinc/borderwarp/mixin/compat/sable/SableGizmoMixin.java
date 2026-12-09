package com.zinzinc.borderwarp.mixin.compat.sable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.zinzinc.borderwarp.Topology;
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
        var bounds = Topology.bounds(SableWorldAccess.level(body));
        Vector3dc target = bounds == null ? pos : new Vector3d(bounds.wrapX(pos.x()), pos.y(), bounds.wrapZ(pos.z()));
        original.call(pipeline, body, target, rotation);
    }
}
