package com.zinzinc.borderwarp.mixin;

import com.zinzinc.borderwarp.Topology;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PersistentEntitySectionManager.class)
public abstract class PersistentEntitySectionManagerMixin {
    @Inject(method = "addEntityWithoutEvent", at = @At("HEAD"))
    private void borderwarp$normalizeBeforeRegistration(EntityAccess access, boolean loaded, CallbackInfoReturnable<Boolean> cir) {
        if (!(access instanceof Entity entity) || !(entity.level() instanceof ServerLevel)) return;
        var bounds = Topology.bounds(entity.level(), entity.getX(), entity.getZ());
        if (bounds != null && Double.isFinite(entity.getX()) && Double.isFinite(entity.getZ())
                && !bounds.contains(entity.getX(), entity.getZ())) {
            // Generated/deserialized entities bypass ServerLevel.addEntity. Normalize before
            // section registration and onAddedToLevel: NeoForge's setPosRaw synchronously
            // loads the destination for added entities, deadlocking a pending FULL task.
            entity.setPos(bounds.wrapX(entity.getX()), entity.getY(), bounds.wrapZ(entity.getZ()));
            entity.setOldPosAndRot();
        }
    }
}
