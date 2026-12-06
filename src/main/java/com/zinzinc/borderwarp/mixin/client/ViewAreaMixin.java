package com.zinzinc.borderwarp.mixin.client;

import com.zinzinc.borderwarp.client.RebasableSection;
import com.zinzinc.borderwarp.client.RebasableViewArea;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ViewArea.class)
public abstract class ViewAreaMixin implements RebasableViewArea {
    @Shadow @Final protected Level level;
    @Shadow protected int sectionGridSizeX;
    @Shadow protected int sectionGridSizeY;
    @Shadow protected int sectionGridSizeZ;
    @Shadow public SectionRenderDispatcher.RenderSection[] sections;

    @Override
    public void borderwarp$rebase(int dx, int dz) {
        // Reindex the toroidal render grid as well as its origins, otherwise repositionCamera resets it.
        for (var section : sections.clone()) {
            ((RebasableSection) section).borderwarp$rebase(dx, dz);
            var origin = section.getOrigin();
            int x = Math.floorMod(origin.getX() >> 4, sectionGridSizeX);
            int y = (origin.getY() - level.getMinBuildHeight()) >> 4;
            int z = Math.floorMod(origin.getZ() >> 4, sectionGridSizeZ);
            sections[(z * sectionGridSizeY + y) * sectionGridSizeX + x] = section;
        }
    }
}
