package com.zinzinc.borderwarp.mixin.compat.sable;

import com.zinzinc.borderwarp.compat.SableWorldAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem", remap = false)
public abstract class SablePhysicsMixin {
    @Inject(method = "updatePose", at = @At("TAIL"))
    private void borderwarp$wrapBody(@Coerce Object sublevel, CallbackInfo ci) { SableWorldAccess.wrapPhysics(this, sublevel); }
}
