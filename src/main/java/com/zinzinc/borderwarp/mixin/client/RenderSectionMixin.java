package com.zinzinc.borderwarp.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.zinzinc.borderwarp.client.RebasableSection;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SectionRenderDispatcher.RenderSection.class)
public abstract class RenderSectionMixin implements RebasableSection {
    @Shadow @Final private Set<BlockEntity> globalBlockEntities;
    @Shadow public abstract BlockPos getOrigin();
    @Shadow public abstract void setOrigin(int x, int y, int z);
    @Shadow public abstract SectionRenderDispatcher.CompiledSection getCompiled();
    @Shadow protected abstract boolean cancelTasks();
    @Shadow abstract void updateGlobalBlockEntities(Collection<BlockEntity> blockEntities);
    @Unique private boolean borderwarp$preserveMesh;

    @Override
    public void borderwarp$rebase(int dx, int dz) {
        BlockPos origin = getOrigin();
        borderwarp$preserveMesh = true;
        try {
            // Terrain vertices and translucent sort data are section-relative: only the origin changes.
            setOrigin(origin.getX() + dx, origin.getY(), origin.getZ() + dz);
        } finally {
            borderwarp$preserveMesh = false;
        }
        var level = Minecraft.getInstance().level;
        var entities = getCompiled().getRenderableBlockEntities();
        for (int i = entities.size() - 1; i >= 0; i--) {
            var replacement = level.getBlockEntity(entities.get(i).getBlockPos().offset(dx, 0, dz));
            if (replacement == null) entities.remove(i);
            else entities.set(i, replacement);
        }
        var replacements = new ArrayList<BlockEntity>();
        synchronized (globalBlockEntities) {
            for (var entity : globalBlockEntities) {
                var replacement = level.getBlockEntity(entity.getBlockPos().offset(dx, 0, dz));
                if (replacement != null) replacements.add(replacement);
            }
        }
        updateGlobalBlockEntities(replacements);
    }

    @WrapOperation(method = "setOrigin", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;reset()V"))
    private void borderwarp$keepCompiled(SectionRenderDispatcher.RenderSection section, Operation<Void> original) {
        if (borderwarp$preserveMesh) cancelTasks();
        else original.call(section);
    }
}
