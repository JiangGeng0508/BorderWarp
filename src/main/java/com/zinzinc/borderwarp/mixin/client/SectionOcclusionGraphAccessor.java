package com.zinzinc.borderwarp.mixin.client;

import java.util.concurrent.Future;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SectionOcclusionGraph.class)
public interface SectionOcclusionGraphAccessor {
    @Accessor("needsFullUpdate") boolean borderwarp$needsFullUpdate();
    @Accessor("fullUpdateTask") Future<?> borderwarp$fullUpdateTask();
}
