package com.zinzinc.borderwarp.mixin.compat.sable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.zinzinc.borderwarp.Topology;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.sublevel.system.ticket.PhysicsChunkTicketManager", remap = false)
public abstract class SablePhysicsTicketsMixin {
    @WrapOperation(method = "isChunkLoadedEnough", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/DistanceManager;inBlockTickingRange(J)Z"))
    private static boolean borderwarp$tickingImages(DistanceManager tickets, long key, Operation<Boolean> original,
                                                    ServerLevel level, int x, int z) {
        if (original.call(tickets, key)) return true;
        var bounds = Topology.chunkBounds(level, x, z);
        if (bounds == null) return false;

        int sourceX = bounds.chunkX(x);
        int sourceZ = bounds.chunkZ(z);
        long sourceKey = ChunkPos.asLong(sourceX, sourceZ);
        if (sourceKey != key && original.call(tickets, sourceKey)) return true;

        // A ticking image can keep the body active once its actual terrain is loaded.
        // The native collider still uses the coordinates requested by Sable.
        if (level.getChunkSource().getChunkNow(sourceX, sourceZ) == null) return false;
        int width = bounds.width() >> 4;
        int depth = bounds.depth() >> 4;
        for (int dx = -width; dx <= width; dx += width) {
            for (int dz = -depth; dz <= depth; dz += depth) {
                long imageKey = ChunkPos.asLong(sourceX + dx, sourceZ + dz);
                if (imageKey != sourceKey && imageKey != key && original.call(tickets, imageKey)) return true;
            }
        }
        return false;
    }
}
