package com.zinzinc.borderwarp.mixin.compat.simulated;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.zinzinc.borderwarp.compat.SableWorldAccess;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler$DragSession", remap = false)
public abstract class PhysicsStaffDragMixin {
    @ModifyExpressionValue(method = "physicsTick", at = @At(value = "INVOKE", target = "Lorg/joml/Vector3d;add(DDD)Lorg/joml/Vector3d;"))
    private Vector3d borderwarp$continuousGoal(Vector3d goal) { return SableWorldAccess.staffGoal(this, goal); }
}
