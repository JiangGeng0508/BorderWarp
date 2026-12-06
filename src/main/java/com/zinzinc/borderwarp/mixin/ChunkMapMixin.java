package com.zinzinc.borderwarp.mixin;

import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.world.MirrorChunks;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin {
    @Shadow @Final private ServerLevel level;
    @Shadow @Final private Int2ObjectMap<?> entityMap;

    @Inject(method = "isChunkTracked", at = @At("HEAD"), cancellable = true)
    private void borderwarp$mirrorTracked(ServerPlayer player, int x, int z, CallbackInfoReturnable<Boolean> cir) {
        if (MirrorChunks.hasImage(player, x, z)) cir.setReturnValue(true);
    }

    @Inject(method = "tick()V", at = @At("TAIL"))
    private void borderwarp$refreshTracking(CallbackInfo ci) {
        if (Topology.bounds(level) == null || level.getGameTime() % 10 != 0) return;
        for (Object tracked : entityMap.values()) {
            ((TrackedEntityAccessor) tracked).borderwarp$updatePlayers(level.players());
        }
    }
}
