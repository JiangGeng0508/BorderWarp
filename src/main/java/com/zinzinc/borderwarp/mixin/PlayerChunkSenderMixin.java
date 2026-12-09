package com.zinzinc.borderwarp.mixin;

import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.world.MirrorChunks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerChunkSender.class)
public abstract class PlayerChunkSenderMixin {
    @Inject(method = "sendChunk", at = @At("HEAD"), cancellable = true)
    private static void borderwarp$hideOutside(ServerGamePacketListenerImpl connection, ServerLevel level, LevelChunk chunk, CallbackInfo ci) {
        var bounds = Topology.chunkBounds(level, chunk.getPos().x, chunk.getPos().z);
        if (bounds == null) return;
        if (!bounds.containsChunk(chunk.getPos().x, chunk.getPos().z)
                || MirrorChunks.consumeRetained(connection.player, chunk.getPos())) ci.cancel();
        else MirrorChunks.sentCanonical(connection.player, chunk.getPos());
    }
}
