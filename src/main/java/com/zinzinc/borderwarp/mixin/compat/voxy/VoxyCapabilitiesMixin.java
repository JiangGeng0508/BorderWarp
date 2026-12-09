package com.zinzinc.borderwarp.mixin.compat.voxy;

import com.zinzinc.borderwarp.client.compat.VoxyCompatibility;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "me.cortex.voxy.client.ServerCapabilities", remap = false)
public abstract class VoxyCapabilitiesMixin {
    @Inject(method = {"lodSync", "farEntities"}, at = @At("HEAD"), cancellable = true)
    private static void borderwarp$viewCoordinatesOnly(CallbackInfoReturnable<Boolean> cir) {
        // LoD 请求和远处实体代理都使用真实坐标，未完成映射前不得继续发送或渲染。
        if (VoxyCompatibility.suspendRealCoordinates()) cir.setReturnValue(false);
    }
}
