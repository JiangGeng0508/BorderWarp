package com.zinzinc.borderwarp.mixin;

import com.zinzinc.borderwarp.world.MirrorChunks;
import com.zinzinc.borderwarp.Topology;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerChunkCache.class)
public abstract class ServerChunkCacheMixin {
    @Shadow @Final ServerLevel level;

    // 直接访问缓存和异步入口也要归一，不能只拦截 Level.getChunk。
    // 不修改 ChunkMap 生成依赖图中已有 holder 的坐标：生成器要求 holder 与请求位置一致。
    @ModifyVariable(method = {
            "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
            "getChunkNow", "getChunkFutureMainThread", "hasChunk"},
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int borderwarp$canonicalX(int x, @Local(argsOnly = true, ordinal = 1) int z) {
        var bounds = Topology.chunkBounds(level, x, z);
        return bounds == null ? x : bounds.chunkX(x);
    }

    @ModifyVariable(method = {
            "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
            "getChunkNow", "getChunkFutureMainThread", "hasChunk"},
            at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private int borderwarp$canonicalZ(int z, @Local(argsOnly = true, ordinal = 0) int x) {
        var bounds = Topology.chunkBounds(level, x, z);
        return bounds == null ? z : bounds.chunkZ(z);
    }

    @Inject(method = "blockChanged", at = @At("HEAD"))
    private void borderwarp$dirty(BlockPos pos, CallbackInfo ci) { MirrorChunks.dirty(level, pos); }
}
