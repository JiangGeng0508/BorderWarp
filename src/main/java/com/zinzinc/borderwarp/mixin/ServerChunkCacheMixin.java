package com.zinzinc.borderwarp.mixin;

import com.zinzinc.borderwarp.world.MirrorChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerChunkCache.class)
public abstract class ServerChunkCacheMixin {
    @Shadow @Final ServerLevel level;
    @Inject(method = "blockChanged", at = @At("HEAD"))
    private void borderwarp$dirty(BlockPos pos, CallbackInfo ci) { MirrorChunks.dirty(level, pos); }
}
