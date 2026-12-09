package com.zinzinc.borderwarp.mixin;

import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.world.MirrorChunks;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.ChunkAccess;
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

    @Inject(method = "updatePlayerStatus", at = @At("TAIL"))
    private void borderwarp$queueOppositeChunks(ServerPlayer player, boolean track, CallbackInfo ci) {
        // updatePlayerStatus 只负责加入/移除玩家；后续移动由 updateChunkTracking 驱动。
        if (track) MirrorChunks.queue(player); else MirrorChunks.forget(player);
    }

    @Inject(method = "updateChunkTracking", at = @At("TAIL"))
    private void borderwarp$updateOppositeChunks(ServerPlayer player, CallbackInfo ci) {
        MirrorChunks.queue(player);
    }

    @Inject(method = "save(Lnet/minecraft/world/level/chunk/ChunkAccess;)Z", at = @At("HEAD"), cancellable = true)
    private void borderwarp$neverPersistImages(ChunkAccess chunk, CallbackInfoReturnable<Boolean> cir) {
        var bounds = Topology.chunkBounds(level, chunk.getPos().x, chunk.getPos().z);
        if (bounds != null && !bounds.containsChunk(chunk.getPos().x, chunk.getPos().z)) {
            // 原版生成邻居可能临时存在，但绝不把边界外地形快照写入 region 文件。
            chunk.setUnsaved(false);
            cir.setReturnValue(false);
        }
    }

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
