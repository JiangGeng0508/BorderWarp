package com.zinzinc.borderwarp.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.zinzinc.borderwarp.client.ClientImages;
import com.zinzinc.borderwarp.client.ClientChunkImages;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    @Inject(method = "handleLevelChunkWithLight", at = @At("TAIL"))
    private void borderwarp$cacheImage(ClientboundLevelChunkWithLightPacket packet, CallbackInfo ci) {
        ClientChunkImages.remember(packet);
    }

    @WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;setPos(DDD)V"))
    private void borderwarp$rebaseChunks(Player player, double x, double y, double z, Operation<Void> original) {
        ClientChunkImages.rebase(player.getX(), player.getZ(), x, z);
        original.call(player, x, y, z);
    }

    @WrapOperation(method = {"handleMoveEntity", "handleTeleportEntity"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;lerpTo(DDDFFI)V"))
    private void borderwarp$entityInterpolation(Entity entity, double x, double y, double z, float yaw, float pitch, int steps, Operation<Void> original) {
        var image = ClientImages.nearest(entity, x, y, z);
        original.call(entity, image.x, image.y, image.z, yaw, pitch, steps);
    }
}
