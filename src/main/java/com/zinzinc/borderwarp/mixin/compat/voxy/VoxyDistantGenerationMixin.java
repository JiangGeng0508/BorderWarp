package com.zinzinc.borderwarp.mixin.compat.voxy;

import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.client.compat.VoxyCompatibility;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "me.cortex.voxy.client.distgen.DistantWorldGenerator", remap = false)
public abstract class VoxyDistantGenerationMixin {
    @Inject(method = "topUp", at = @At("HEAD"), cancellable = true)
    private void borderwarp$noCanonicalGeneration(ServerPlayer player, int maxInFlight, int radius, CallbackInfoReturnable<Boolean> cir) {
        // 生成器的 ticket/完成位图使用真实坐标；环绕维度改为摄取已接收的客户端区块。
        if (VoxyCompatibility.active() && Topology.bounds(player.level()) != null) cir.setReturnValue(false);
    }
}
