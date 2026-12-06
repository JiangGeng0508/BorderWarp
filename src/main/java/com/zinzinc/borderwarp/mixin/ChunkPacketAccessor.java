package com.zinzinc.borderwarp.mixin;

import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ClientboundLevelChunkWithLightPacket.class)
public interface ChunkPacketAccessor {
    @Mutable @Accessor("x") void borderwarp$setX(int value);
    @Mutable @Accessor("z") void borderwarp$setZ(int value);
}
