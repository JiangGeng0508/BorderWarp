package com.zinzinc.borderwarp.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.zinzinc.borderwarp.client.RebasableLevelRenderer;
import com.zinzinc.borderwarp.client.ClientChunkImages;
import com.zinzinc.borderwarp.client.RebasableViewArea;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.culling.Frustum;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin implements RebasableLevelRenderer {
    @Shadow private ViewArea viewArea;
    @Shadow @Final private SectionOcclusionGraph sectionOcclusionGraph;
    @Shadow protected abstract void applyFrustum(Frustum frustum);
    @Unique private boolean borderwarp$awaitingVisibility;

    @Override
    public void borderwarp$rebase(int dx, int dz) {
        if (viewArea == null) return;
        // Finish the old graph's worker before changing the grid it reads. Keep the visible list alive
        // while vanilla builds a graph for the translated coordinates.
        sectionOcclusionGraph.waitAndReset(viewArea);
        ((RebasableViewArea) viewArea).borderwarp$rebase(dx, dz);
        borderwarp$awaitingVisibility = true;
    }

    @WrapOperation(method = "setupRender", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/SectionOcclusionGraph;update(ZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/culling/Frustum;Ljava/util/List;)V"))
    private void borderwarp$buildVisibility(SectionOcclusionGraph graph, boolean smartCull, Camera camera,
            Frustum frustum, List<SectionRenderDispatcher.RenderSection> sections, Operation<Void> original) {
        original.call(graph, smartCull, camera, frustum, borderwarp$awaitingVisibility ? new ArrayList<>() : sections);
    }

    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;pollLightUpdates()V"))
    private void borderwarp$finishDestinationLight(ClientLevel level, Operation<Void> original) {
        if (!ClientChunkImages.pollLightAfterWrap(level)) original.call(level);
    }

    @Inject(method = "applyFrustum", at = @At("HEAD"), cancellable = true)
    private void borderwarp$keepVisibleTerrain(Frustum frustum, CallbackInfo ci) {
        if (!borderwarp$awaitingVisibility) return;
        var graph = (SectionOcclusionGraphAccessor) sectionOcclusionGraph;
        var task = graph.borderwarp$fullUpdateTask();
        if (graph.borderwarp$needsFullUpdate() || task == null || !task.isDone()) ci.cancel();
        else borderwarp$awaitingVisibility = false;
    }

    @Inject(method = "setupRender", at = @At("TAIL"))
    private void borderwarp$finishVisibility(Camera camera, Frustum frustum, boolean captured, boolean spectator, CallbackInfo ci) {
        // consumeFrustumUpdate can fire just before the worker's Future completes. Retry explicitly
        // so that a stationary camera cannot keep the fallback list indefinitely.
        if (borderwarp$awaitingVisibility && !captured) applyFrustum(LevelRenderer.offsetFrustum(frustum));
    }

    @Inject(method = "allChanged", at = @At("HEAD"))
    private void borderwarp$resetVisibility(CallbackInfo ci) {
        borderwarp$awaitingVisibility = false;
    }
}
