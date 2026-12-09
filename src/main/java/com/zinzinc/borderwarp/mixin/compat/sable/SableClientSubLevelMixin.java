package com.zinzinc.borderwarp.mixin.compat.sable;

import com.zinzinc.borderwarp.client.compat.SableClientImages;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.sublevel.ClientSubLevel", remap = false)
public abstract class SableClientSubLevelMixin {
    @Inject(method = {"<init>", "tick", "setInitialPosesFrom"}, at = @At("RETURN"))
    private void borderwarp$projectPoses(CallbackInfo ci) { SableClientImages.align(this); }

    @Inject(method = "tick", at = @At("HEAD"))
    private void borderwarp$rebaseBeforeHistory(CallbackInfo ci) { SableClientImages.align(this); }
}
