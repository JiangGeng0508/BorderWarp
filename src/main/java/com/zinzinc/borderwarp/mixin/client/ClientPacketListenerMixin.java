package com.zinzinc.borderwarp.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.zinzinc.borderwarp.client.ClientImages;
import com.zinzinc.borderwarp.client.ClientView;
import com.zinzinc.borderwarp.client.EntityImageAccess;
import com.zinzinc.borderwarp.Topology;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.PacketUtils;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    @Inject(method = "handleMovePlayer", at = @At("TAIL"))
    private void borderwarp$alignImagesAfterCorrection(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        // 合法位置校正后立即对齐远端映像，避免等到下个客户端 tick 才切换周期。
        ClientImages.updateImages();
    }


    @WrapMethod(method = "handleForgetLevelChunk")
    private void borderwarp$unloadImage(ClientboundForgetLevelChunkPacket packet, Operation<Void> original) {
        // Convert once before every consumer, including renderer mixins at RETURN.
        // Converting only vanilla's pos() calls leaves Sodium removing a different
        // chunk's ready status while its terrain remains in the client cache.
        var minecraft = Minecraft.getInstance();
        PacketUtils.ensureRunningOnSameThread(packet, (ClientPacketListener) (Object) this, minecraft);
        var image = ClientView.chunk(packet.pos());
        // Keep stale subscription unloads away from both the cache and renderer hooks.
        if (ClientView.keepVisibleChunk(image)) return;
        original.call(image.equals(packet.pos()) ? packet : new ClientboundForgetLevelChunkPacket(image));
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

    // ClientboundMoveEntityPacket 是相对增量包，没有可直接取模的绝对 x/z。
    // 解码后只把目标放进实体当前的连续坐标系，保留原版编解码基准和插值进度。
    // 映像切换统一由 updateImages 按当前位置处理；若按目标切换，目标和当前位置
    // 位于玩家最近映像切线两侧时，收包与 tick 会反复把实体移到相反的周期。
    @WrapOperation(method = {"handleMoveEntity", "handleTeleportEntity"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;lerpTo(DDDFFI)V"))
    private void borderwarp$entityInterpolation(Entity entity, double x, double y, double z, float yaw, float pitch, int steps, Operation<Void> original) {
        // Living entities and boats project their stored targets in lerpTo itself. Keep the
        // wire coordinates intact for Sable's sublevel dispatch before that final write.
        if (entity instanceof EntityImageAccess) {
            original.call(entity, x, y, z, yaw, pitch, steps);
            return;
        }
        var image = Topology.nearest(entity.level(), new Vec3(x, y, z), entity.position());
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
