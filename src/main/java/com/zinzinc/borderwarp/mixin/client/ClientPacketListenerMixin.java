package com.zinzinc.borderwarp.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.zinzinc.borderwarp.client.ClientImages;
import com.zinzinc.borderwarp.client.ClientView;
import com.zinzinc.borderwarp.Topology;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    @Unique private Vec3 borderwarp$wrapVelocity;

    @Inject(method = "handleForgetLevelChunk", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientChunkCache;drop(Lnet/minecraft/world/level/ChunkPos;)V"), cancellable = true)
    private void borderwarp$ignoreOldViewUnload(ClientboundForgetLevelChunkPacket packet, CallbackInfo ci) {
        // Old and new views can overlap in small worlds. A late old-view unload must not delete
        // a translated chunk or queue removal of its newly installed lighting.
        if (ClientView.keepVisibleChunk(ClientView.chunk(packet.pos()))) ci.cancel();
    }

    @ModifyExpressionValue(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundPlayerPositionPacket;getX()D"))
    private double borderwarp$playerX(double x, ClientboundPlayerPositionPacket packet) {
        return packet.getRelativeArguments().contains(RelativeMovement.X) ? x : ClientView.offset().clientX(x);
    }

    @ModifyExpressionValue(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundPlayerPositionPacket;getZ()D"))
    private double borderwarp$playerZ(double z, ClientboundPlayerPositionPacket packet) {
        return packet.getRelativeArguments().contains(RelativeMovement.Z) ? z : ClientView.offset().clientZ(z);
    }

    @WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;setPos(DDD)V"))
    private void borderwarp$rebaseChunks(Player player, double x, double y, double z, Operation<Void> original) {
        boolean wrapped = ClientView.consumeWrap();
        borderwarp$wrapVelocity = wrapped ? player.getDeltaMovement() : null;
        original.call(player, x, y, z);
    }

    @WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;setDeltaMovement(DDD)V"))
    private void borderwarp$preserveVelocity(Player player, double x, double y, double z, Operation<Void> original) {
        var velocity = borderwarp$wrapVelocity;
        borderwarp$wrapVelocity = null;
        if (velocity == null) original.call(player, x, y, z);
        else original.call(player, velocity.x, velocity.y, velocity.z);
    }

    @WrapOperation(method = {"handleMoveEntity", "handleTeleportEntity"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;lerpTo(DDDFFI)V"))
    private void borderwarp$entityInterpolation(Entity entity, double x, double y, double z, float yaw, float pitch, int steps, Operation<Void> original) {
        var image = ClientImages.nearest(entity, x, y, z);
        var current = Topology.nearest(entity.level(), entity.position(), image);
        double dx = current.x - entity.getX(), dz = current.z - entity.getZ();
        if (Math.abs(dx) > 0.01 || Math.abs(dz) > 0.01) ClientImages.shift(entity, dx, dz);
        original.call(entity, image.x, image.y, image.z, yaw, pitch, steps);
    }

    @WrapOperation(method = "handleAddEntity", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;recreateFromPacket(Lnet/minecraft/network/protocol/game/ClientboundAddEntityPacket;)V"))
    private void borderwarp$spawnImage(Entity entity, ClientboundAddEntityPacket packet, Operation<Void> original) {
        original.call(entity, packet);
        var image = ClientImages.nearest(entity, entity.getX(), entity.getY(), entity.getZ());
        ClientImages.shift(entity, image.x - entity.getX(), image.z - entity.getZ());
        entity.setOldPosAndRot();
    }

    @WrapOperation(method = "handleMoveVehicle", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;absMoveTo(DDDFF)V"))
    private void borderwarp$vehicleImage(Entity entity, double x, double y, double z, float yaw, float pitch, Operation<Void> original) {
        var image = ClientView.image(x, y, z);
        original.call(entity, image.x, image.y, image.z, yaw, pitch);
    }

    @WrapOperation(method = "handleSetEntityPassengersPacket", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;startRiding(Lnet/minecraft/world/entity/Entity;Z)Z"))
    private boolean borderwarp$mountImage(Entity passenger, Entity vehicle, boolean force, Operation<Boolean> original) {
        var reference = passenger == Minecraft.getInstance().player ? passenger.position() : vehicle.position();
        var image = Topology.nearest(vehicle.level(), vehicle.position(), reference);
        double dx = image.x - vehicle.getX(), dz = image.z - vehicle.getZ();
        for (var member : vehicle.getSelfAndPassengers().toList())
            ClientImages.shift(member, dx, dz);
        return original.call(passenger, vehicle, force);
    }

    @Inject(method = {"handleLogin", "handleRespawn"}, at = @At("TAIL"))
    private void borderwarp$resetView(CallbackInfo ci) { ClientView.clear(); }
}
