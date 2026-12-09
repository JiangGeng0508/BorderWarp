package com.zinzinc.borderwarp.mixin.compat.sable;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.zinzinc.borderwarp.client.compat.SableClientImages;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Coerce;

@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.network.client.SubLevelSnapshotInterpolator", remap = false)
public abstract class SableInterpolatorMixin {
    @WrapMethod(method = "receiveSnapshot")
    private void borderwarp$unwrapSample(int tick, @Coerce Object pose, Operation<Void> original) {
        original.call(tick, SableClientImages.snapshot(this, pose));
    }

    @WrapMethod(method = "setFirstPoses")
    private void borderwarp$initialSamples(@Coerce Object a, @Coerce Object b, Operation<Void> original) {
        original.call(SableClientImages.snapshot(this, a), SableClientImages.snapshot(this, b));
    }
}
