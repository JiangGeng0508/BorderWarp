package com.zinzinc.borderwarp.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.world.VehicleMovementAccess;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class InteractionMixin implements VehicleMovementAccess {
    @Shadow public ServerPlayer player;
    @Shadow private double vehicleFirstGoodX;
    @Shadow private double vehicleFirstGoodY;
    @Shadow private double vehicleFirstGoodZ;
    @Shadow private double vehicleLastGoodX;
    @Shadow private double vehicleLastGoodY;
    @Shadow private double vehicleLastGoodZ;

    @Override
    public void borderwarp$resetVehiclePosition(Entity vehicle) {
        vehicleFirstGoodX = vehicleLastGoodX = vehicle.getX();
        vehicleFirstGoodY = vehicleLastGoodY = vehicle.getY();
        vehicleFirstGoodZ = vehicleLastGoodZ = vehicle.getZ();
    }

    @ModifyExpressionValue(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket;getX(D)D"))
    private double borderwarp$movementX(double x) {
        var bounds = Topology.bounds(player.level());
        return bounds == null || !Double.isFinite(x) ? x : bounds.nearestX(x, player.getX());
    }

    @ModifyExpressionValue(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket;getZ(D)D"))
    private double borderwarp$movementZ(double z) {
        var bounds = Topology.bounds(player.level());
        return bounds == null || !Double.isFinite(z) ? z : bounds.nearestZ(z, player.getZ());
    }

    @ModifyExpressionValue(method = "handleMoveVehicle", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ServerboundMoveVehiclePacket;getX()D"))
    private double borderwarp$vehicleX(double x) {
        var bounds = Topology.bounds(player.level());
        return bounds == null || !Double.isFinite(x) ? x : bounds.nearestX(x, player.getRootVehicle().getX());
    }

    @ModifyExpressionValue(method = "handleMoveVehicle", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ServerboundMoveVehiclePacket;getZ()D"))
    private double borderwarp$vehicleZ(double z) {
        var bounds = Topology.bounds(player.level());
        return bounds == null || !Double.isFinite(z) ? z : bounds.nearestZ(z, player.getRootVehicle().getZ());
    }

    @WrapOperation(method = "handlePlayerAction", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ServerboundPlayerActionPacket;getPos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos borderwarp$breakPosition(ServerboundPlayerActionPacket packet, Operation<BlockPos> original) {
        return Topology.canonical(player.level(), original.call(packet));
    }

    @WrapOperation(method = "handleUseItemOn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ServerboundUseItemOnPacket;getHitResult()Lnet/minecraft/world/phys/BlockHitResult;"))
    private BlockHitResult borderwarp$usePosition(ServerboundUseItemOnPacket packet, Operation<BlockHitResult> original) {
        BlockHitResult hit = original.call(packet);
        BlockPos pos = Topology.canonical(player.level(), hit.getBlockPos());
        if (pos.equals(hit.getBlockPos())) return hit;
        var offset = pos.subtract(hit.getBlockPos());
        return new BlockHitResult(hit.getLocation().add(offset.getX(), 0, offset.getZ()), hit.getDirection(), pos, hit.isInside());
    }
}
