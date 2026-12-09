package com.zinzinc.borderwarp.mixin.compat.voxy;

import com.zinzinc.borderwarp.client.compat.VoxyCompatibility;
import com.zinzinc.borderwarp.compat.VoxyCacheNamespace;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "me.cortex.voxy.commonImpl.WorldIdentifier", remap = false)
public abstract class VoxyWorldIdentifierMixin {
    @Shadow @Final public ResourceKey<Level> key;

    @Inject(method = "getWorldId()Ljava/lang/String;", at = @At("RETURN"), cancellable = true)
    private void borderwarp$isolateViewStore(CallbackInfoReturnable<String> cir) {
        cir.setReturnValue(VoxyCacheNamespace.isolate(cir.getReturnValue(), VoxyCompatibility.bounds(key.location())));
    }
}
