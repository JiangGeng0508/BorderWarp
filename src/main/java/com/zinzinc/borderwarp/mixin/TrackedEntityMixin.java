package com.zinzinc.borderwarp.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.zinzinc.borderwarp.Topology;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class TrackedEntityMixin {
    @Shadow @Final private Entity entity;

    @WrapOperation(method = "updatePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;subtract(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 borderwarp$trackingDistance(Vec3 playerPosition, Vec3 entityPosition, Operation<Vec3> original) {
        return original.call(Topology.nearest(entity.level(), playerPosition, entityPosition), entityPosition);
    }

    @WrapOperation(method = "updatePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ChunkMap;isChunkTracked(Lnet/minecraft/server/level/ServerPlayer;II)Z"))
    private boolean borderwarp$keepRiddenVehicle(ChunkMap chunks, ServerPlayer player, int x, int z, Operation<Boolean> original) {
        // The destination's normal chunk subscriptions can lag one tick behind the wrap teleport.
        return (Topology.bounds(entity.level()) != null && entity.hasIndirectPassenger(player))
                || original.call(chunks, player, x, z);
    }
}
