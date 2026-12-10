package com.zinzinc.borderwarp.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.world.MovementFrames;
import java.util.Set;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerTeleportMixin {
    @Shadow private Vec3 awaitingPositionFromClient;

    @WrapOperation(method = "teleport(DDDFFLjava/util/Set;)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;absMoveTo(DDDFF)V"))
    private void borderwarp$canonicalTeleport(ServerPlayer player, double x, double y, double z, float yaw, float pitch,
            Operation<Void> original, @Local(argsOnly = true) Set<RelativeMovement> relative,
            @Share("borderwarp$teleportPacketPosition") LocalRef<Vec3> wirePosition) {
        var bounds = Topology.bounds(player.level(), x, z);
        if (bounds == null || !Double.isFinite(x) || !Double.isFinite(z)) {
            original.call(player, x, y, z, yaw, pitch);
            return;
        }
        // Match Entity.absMoveTo's horizontal limit before choosing the periodic image.
        double targetX = Mth.clamp(x, -3.0E7, 3.0E7);
        double targetZ = Mth.clamp(z, -3.0E7, 3.0E7);
        double canonicalX = bounds.wrapX(targetX), canonicalZ = bounds.wrapZ(targetZ);
        double fromX = player.getX(), fromZ = player.getZ();
        original.call(player, canonicalX, y, canonicalZ, yaw, pitch);
        boolean rebased = MovementFrames.positionTeleported(player, (int) Math.rint(canonicalX - targetX),
                (int) Math.rint(canonicalZ - targetZ));
        if (canonicalX == x && canonicalZ == z) return;

        // The acknowledgement must use the same position as the entity and never wrap it again.
        awaitingPositionFromClient = new Vec3(canonicalX, y, canonicalZ);
        double wireX = relative.contains(RelativeMovement.X) ? (rebased ? targetX : canonicalX) - fromX : canonicalX;
        double wireZ = relative.contains(RelativeMovement.Z) ? (rebased ? targetZ : canonicalZ) - fromZ : canonicalZ;
        wirePosition.set(new Vec3(wireX, y, wireZ));
    }

    @WrapOperation(method = "teleport(DDDFFLjava/util/Set;)V", at = @At(value = "NEW",
            target = "(DDDFFLjava/util/Set;I)Lnet/minecraft/network/protocol/game/ClientboundPlayerPositionPacket;"))
    private ClientboundPlayerPositionPacket borderwarp$teleportPacket(double x, double y, double z,
            float yaw, float pitch, Set<RelativeMovement> relative, int id,
            Operation<ClientboundPlayerPositionPacket> original,
            @Share("borderwarp$teleportPacketPosition") LocalRef<Vec3> wirePosition) {
        var position = wirePosition.get();
        return position == null ? original.call(x, y, z, yaw, pitch, relative, id)
                : original.call(position.x, y, position.z, yaw, pitch, relative, id);
    }
}
