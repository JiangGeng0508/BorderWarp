package com.zinzinc.borderwarp.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.zinzinc.borderwarp.client.ClientView;
import java.util.List;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ClientPacketListener.class)
public abstract class ClientEffectPacketMixin {

    @ModifyExpressionValue(method = "handleSoundEvent", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundSoundPacket;getX()D"))
    private double borderwarp$handleSoundEventX(double value) {
        var player = Minecraft.getInstance().player;
        return ClientView.image(value, 0, player == null ? 0 : player.getZ()).x;
    }

    @ModifyExpressionValue(method = "handleSoundEvent", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundSoundPacket;getZ()D"))
    private double borderwarp$handleSoundEventZ(double value) {
        var player = Minecraft.getInstance().player;
        return ClientView.image(player == null ? 0 : player.getX(), 0, value).z;
    }

    @ModifyExpressionValue(method = "handleParticleEvent", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundLevelParticlesPacket;getX()D"))
    private double borderwarp$handleParticleEventX(double value) {
        var player = Minecraft.getInstance().player;
        return ClientView.image(value, 0, player == null ? 0 : player.getZ()).x;
    }

    @ModifyExpressionValue(method = "handleParticleEvent", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundLevelParticlesPacket;getZ()D"))
    private double borderwarp$handleParticleEventZ(double value) {
        var player = Minecraft.getInstance().player;
        return ClientView.image(player == null ? 0 : player.getX(), 0, value).z;
    }

    @ModifyExpressionValue(method = "handleExplosion", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundExplodePacket;getX()D"))
    private double borderwarp$handleExplosionX(double value) {
        var player = Minecraft.getInstance().player;
        return ClientView.image(value, 0, player == null ? 0 : player.getZ()).x;
    }

    @ModifyExpressionValue(method = "handleExplosion", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundExplodePacket;getZ()D"))
    private double borderwarp$handleExplosionZ(double value) {
        var player = Minecraft.getInstance().player;
        return ClientView.image(player == null ? 0 : player.getX(), 0, value).z;
    }

    @ModifyExpressionValue(method = "handleExplosion", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundExplodePacket;getToBlow()Ljava/util/List;"))
    private List<BlockPos> borderwarp$explosionBlocks(List<BlockPos> blocks) { return blocks.stream().map(ClientView::image).toList(); }
}
