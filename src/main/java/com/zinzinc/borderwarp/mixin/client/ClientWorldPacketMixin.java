package com.zinzinc.borderwarp.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.zinzinc.borderwarp.client.ClientView;
import java.util.List;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundChunksBiomesPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ClientPacketListener.class)
public abstract class ClientWorldPacketMixin {

    @ModifyExpressionValue(method = "handleLevelChunkWithLight", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundLevelChunkWithLightPacket;getX()I"))
    private int borderwarp$handleLevelChunkWithLightX(int value, ClientboundLevelChunkWithLightPacket packet) {
        return ClientView.chunk(new ChunkPos(value, packet.getZ())).x;
    }

    @ModifyExpressionValue(method = "handleLevelChunkWithLight", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundLevelChunkWithLightPacket;getZ()I"))
    private int borderwarp$handleLevelChunkWithLightZ(int value, ClientboundLevelChunkWithLightPacket packet) {
        return ClientView.chunk(new ChunkPos(packet.getX(), value)).z;
    }

    @ModifyExpressionValue(method = "handleLightUpdatePacket", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundLightUpdatePacket;getX()I"))
    private int borderwarp$handleLightUpdatePacketX(int value, ClientboundLightUpdatePacket packet) {
        return ClientView.chunk(new ChunkPos(value, packet.getZ())).x;
    }

    @ModifyExpressionValue(method = "handleLightUpdatePacket", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundLightUpdatePacket;getZ()I"))
    private int borderwarp$handleLightUpdatePacketZ(int value, ClientboundLightUpdatePacket packet) {
        return ClientView.chunk(new ChunkPos(packet.getX(), value)).z;
    }

    @ModifyExpressionValue(method = "handleSetChunkCacheCenter", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundSetChunkCacheCenterPacket;getX()I"))
    private int borderwarp$handleSetChunkCacheCenterX(int value) { return ClientView.offset().chunkX(value); }

    @ModifyExpressionValue(method = "handleSetChunkCacheCenter", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundSetChunkCacheCenterPacket;getZ()I"))
    private int borderwarp$handleSetChunkCacheCenterZ(int value) { return ClientView.offset().chunkZ(value); }

    @ModifyExpressionValue(method = "handleBlockUpdate", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundBlockUpdatePacket;getPos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos borderwarp$handleBlockUpdate(BlockPos pos) { return ClientView.image(pos); }

    @ModifyExpressionValue(method = "handleBlockEntityData", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundBlockEntityDataPacket;getPos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos borderwarp$handleBlockEntityData(BlockPos pos) { return ClientView.image(pos); }

    @ModifyExpressionValue(method = "handleOpenSignEditor", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundOpenSignEditorPacket;getPos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos borderwarp$handleOpenSignEditor(BlockPos pos) { return ClientView.image(pos); }

    @ModifyExpressionValue(method = "handleBlockEvent", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundBlockEventPacket;getPos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos borderwarp$handleBlockEvent(BlockPos pos) { return ClientView.image(pos); }

    @ModifyExpressionValue(method = "handleBlockDestruction", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundBlockDestructionPacket;getPos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos borderwarp$handleBlockDestruction(BlockPos pos) { return ClientView.image(pos); }

    @ModifyExpressionValue(method = "handleLevelEvent", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundLevelEventPacket;getPos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos borderwarp$handleLevelEvent(BlockPos pos) { return ClientView.image(pos); }

    @ModifyExpressionValue(method = "handleSetSpawn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundSetDefaultSpawnPositionPacket;getPos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos borderwarp$handleSetSpawn(BlockPos pos) { return ClientView.image(pos); }

    @ModifyExpressionValue(method = {"handleForgetLevelChunk", "queueLightRemoval"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundForgetLevelChunkPacket;pos()Lnet/minecraft/world/level/ChunkPos;"))
    private ChunkPos borderwarp$forgetPosition(ChunkPos pos) { return ClientView.chunk(pos); }

    @ModifyExpressionValue(method = "handleChunksBiomes", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundChunksBiomesPacket;chunkBiomeData()Ljava/util/List;"))
    private List<ClientboundChunksBiomesPacket.ChunkBiomeData> borderwarp$biomes(List<ClientboundChunksBiomesPacket.ChunkBiomeData> chunks) {
        return chunks.stream().map(data -> new ClientboundChunksBiomesPacket.ChunkBiomeData(ClientView.chunk(data.pos()), data.buffer())).toList();
    }
}
