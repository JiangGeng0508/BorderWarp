package com.zinzinc.borderwarp.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.zinzinc.borderwarp.client.ClientImages;
import com.zinzinc.borderwarp.client.ClientChunkImages;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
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
        if (ClientChunkImages.keepRebasedChunk(packet.pos())) ci.cancel();
    }

    @WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;setPos(DDD)V"))
    private void borderwarp$rebaseChunks(Player player, double x, double y, double z, Operation<Void> original) {
        boolean wrapped = ClientChunkImages.rebase(player.getX(), player.getZ(), x, z);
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
        original.call(entity, image.x, image.y, image.z, yaw, pitch, steps);
    }
}
