package com.zinzinc.borderwarp.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.zinzinc.borderwarp.client.ClientView;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundChunksBiomesPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ClientPacketListener.class)
public abstract class ClientWorldPacketMixin {

    @ModifyExpressionValue(method = "handleLevelChunkWithLight", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundLevelChunkWithLightPacket;getX()I"))
    private int borderwarp$handleLevelChunkWithLightX(int value) { return ClientView.offset().chunkX(value); }

    @ModifyExpressionValue(method = "handleLevelChunkWithLight", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundLevelChunkWithLightPacket;getZ()I"))
    private int borderwarp$handleLevelChunkWithLightZ(int value) { return ClientView.offset().chunkZ(value); }

    @ModifyExpressionValue(method = "handleLightUpdatePacket", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundLightUpdatePacket;getX()I"))
    private int borderwarp$handleLightUpdatePacketX(int value) { return ClientView.offset().chunkX(value); }

    @ModifyExpressionValue(method = "handleLightUpdatePacket", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundLightUpdatePacket;getZ()I"))
    private int borderwarp$handleLightUpdatePacketZ(int value) { return ClientView.offset().chunkZ(value); }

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

    @WrapOperation(method = "handleChunkBlocksUpdate", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundSectionBlocksUpdatePacket;runUpdates(Ljava/util/function/BiConsumer;)V"))
    private void borderwarp$sectionUpdates(ClientboundSectionBlocksUpdatePacket packet,
            BiConsumer<BlockPos, BlockState> consumer, Operation<Void> original) {
        original.call(packet, (BiConsumer<BlockPos, BlockState>) (pos, state) -> consumer.accept(ClientView.image(pos), state));
    }

    @ModifyExpressionValue(method = "handleChunksBiomes", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundChunksBiomesPacket;chunkBiomeData()Ljava/util/List;"))
    private List<ClientboundChunksBiomesPacket.ChunkBiomeData> borderwarp$biomes(List<ClientboundChunksBiomesPacket.ChunkBiomeData> chunks) {
        return chunks.stream().map(data -> new ClientboundChunksBiomesPacket.ChunkBiomeData(ClientView.chunk(data.pos()), data.buffer())).toList();
    }
}
