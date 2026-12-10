package com.zinzinc.borderwarp.mixin.compat.voxy;

import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.client.compat.VoxyCompatibility;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "me.cortex.voxy.common.world.service.VoxelIngestService", remap = false)
public abstract class VoxyIngestMixin {
    @Unique private static boolean borderwarp$reject(LevelChunk chunk) {
        if (!VoxyCompatibility.active()) return false;
        if (chunk == null) return VoxyCompatibility.suspendRealCoordinates();
        return chunk.getLevel().isClientSide ? !Topology.clientReady() : Topology.bounds(chunk.getLevel()) != null;
    }

    @Inject(method = "tryIngestChunk", at = @At("HEAD"), cancellable = true)
    private static void borderwarp$viewChunksOnly(@Coerce Object id, LevelChunk chunk, CallbackInfoReturnable<Boolean> cir) {
        if (borderwarp$reject(chunk)) cir.setReturnValue(false);
    }

    @Inject(method = "rawIngest0(Lme/cortex/voxy/common/world/WorldEngine;Lnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/world/level/chunk/LevelChunkSection;IIILnet/minecraft/world/level/chunk/DataLayer;Lnet/minecraft/world/level/chunk/DataLayer;Lme/cortex/voxy/common/world/service/VoxelIngestService$IngestBatch;)Z",
            at = @At("HEAD"), cancellable = true)
    private void borderwarp$noRawCanonicalWrites(@Coerce Object engine, LevelChunk chunk, LevelChunkSection section,
            int x, int y, int z, DataLayer blockLight, DataLayer skyLight, @Coerce Object batch, CallbackInfoReturnable<Boolean> cir) {
        if (borderwarp$reject(chunk)) cir.setReturnValue(false);
    }
}
