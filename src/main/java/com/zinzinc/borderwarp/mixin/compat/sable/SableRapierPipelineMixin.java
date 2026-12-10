package com.zinzinc.borderwarp.mixin.compat.sable;

import com.zinzinc.borderwarp.compat.SableConstraints;
import com.zinzinc.borderwarp.compat.SableWorldAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.physics.impl.rapier.RapierPhysicsPipeline", remap = false)
public abstract class SableRapierPipelineMixin implements SableConstraints.Pipeline {
    @Unique private final SableConstraints borderwarp$constraints = new SableConstraints();

    @Override
    public SableConstraints borderwarp$constraints() { return borderwarp$constraints; }

    @Inject(method = "addConstraint", at = @At("RETURN"))
    private void borderwarp$rememberJoint(@Coerce Object a, @Coerce Object b, @Coerce Object config,
            CallbackInfoReturnable<Object> cir) {
        SableWorldAccess.trackConstraint(borderwarp$constraints, a, b, config, cir.getReturnValue());
    }

    @Inject(method = "remove(Ldev/ryanhcode/sable/sublevel/ServerSubLevel;)V", at = @At("RETURN"))
    private void borderwarp$forgetBody(@Coerce Object body, CallbackInfo ci) {
        borderwarp$constraints.removeBody(body);
    }
}
