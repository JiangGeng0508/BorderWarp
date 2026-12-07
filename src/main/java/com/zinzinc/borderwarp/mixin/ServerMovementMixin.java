package com.zinzinc.borderwarp.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.zinzinc.borderwarp.world.MovementFrames;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerMovementMixin {
    @Shadow public ServerPlayer player;

    @WrapMethod(method = "handleMovePlayer")
    private void borderwarp$playerFrame(ServerboundMovePlayerPacket packet, Operation<Void> original) {
        try (var frame = MovementFrames.begin(player, player)) { original.call(packet); }
    }

    @WrapMethod(method = "handleMoveVehicle")
    private void borderwarp$vehicleFrame(ServerboundMoveVehiclePacket packet, Operation<Void> original) {
        try (var frame = MovementFrames.begin(player, player.getRootVehicle())) { original.call(packet); }
    }

    // 原版的移动校验保存了包内局部坐标；仅在该方法读取时返回同一连续坐标系的值。
    @WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;getX()D"))
    private double borderwarp$playerX(ServerPlayer entity, Operation<Double> original) {
        return MovementFrames.x(entity, original.call(entity));
    }

    @WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;getZ()D"))
    private double borderwarp$playerZ(ServerPlayer entity, Operation<Double> original) {
        return MovementFrames.z(entity, original.call(entity));
    }

    @WrapOperation(method = "handleMoveVehicle", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;getX()D"))
    private double borderwarp$vehicleX(Entity entity, Operation<Double> original) {
        return MovementFrames.x(entity, original.call(entity));
    }

    @WrapOperation(method = "handleMoveVehicle", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;getZ()D"))
    private double borderwarp$vehicleZ(Entity entity, Operation<Double> original) {
        return MovementFrames.z(entity, original.call(entity));
    }

    @WrapOperation(method = {"handleMovePlayer", "handleMoveVehicle"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerChunkCache;move(Lnet/minecraft/server/level/ServerPlayer;)V"))
    private void borderwarp$publishFrameBeforeChunks(ServerChunkCache cache, ServerPlayer player, Operation<Void> original) {
        // 先更新客户端偏移，再发区块中心及卸载包；否则旧偏移会卸载仍可复用的区块。
        MovementFrames.commit(player);
        original.call(cache, player);
    }
}
