package com.zinzinc.borderwarp.mixin.compat.voxy;

import com.zinzinc.borderwarp.client.compat.VoxyCompatibility;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "me.cortex.voxy.client.VoxyClientNetwork", remap = false)
public abstract class VoxyNetworkMixin {
    @Inject(method = "isServerAuthoritative", at = @At("HEAD"), cancellable = true)
    private static void borderwarp$localViewIngestion(CallbackInfoReturnable<Boolean> cir) {
        if (VoxyCompatibility.suspendRealCoordinates()) cir.setReturnValue(false);
    }

    @Inject(method = {"handleHello", "handleHelloV2", "handleSectionData",
            "handleBlockMaps", "handleBiomeMaps", "handleMappingDelta"}, at = @At("HEAD"), cancellable = true)
    private void borderwarp$ignoreCanonicalStream(CallbackInfo ci) {
        // 只关闭当前环绕维度的真实坐标协议；不能把服务端映射表写入本地显示坐标库。
        if (VoxyCompatibility.suspendRealCoordinates()) ci.cancel();
    }
}
