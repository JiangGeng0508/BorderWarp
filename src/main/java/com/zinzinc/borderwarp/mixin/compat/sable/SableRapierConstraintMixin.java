package com.zinzinc.borderwarp.mixin.compat.sable;

import com.zinzinc.borderwarp.compat.SableConstraints;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.physics.impl.rapier.constraint.RapierConstraintHandle", remap = false)
public abstract class SableRapierConstraintMixin implements SableConstraints.Handle {
    @Unique @Nullable private Runnable borderwarp$removalListener;

    @Override
    public void borderwarp$setRemovalListener(@Nullable Runnable listener) {
        borderwarp$removalListener = listener;
    }

    @Inject(method = "remove", at = @At("RETURN"))
    private void borderwarp$forgetJoint(CallbackInfo ci) {
        if (borderwarp$removalListener != null) borderwarp$removalListener.run();
    }
}
