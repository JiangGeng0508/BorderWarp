package com.zinzinc.borderwarp.mixin.client;

import com.zinzinc.borderwarp.client.ClientImages;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Entity.class)
public abstract class ClientEntityMixin {
    @ModifyVariable(method = "setPosRaw", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private double borderwarp$imageX(double x) {
        Entity self = (Entity) (Object) this;
        return self.level().isClientSide ? ClientImages.nearest(self, x, self.getY(), self.getZ()).x : x;
    }

    @ModifyVariable(method = "setPosRaw", at = @At("HEAD"), argsOnly = true, ordinal = 2)
    private double borderwarp$imageZ(double z) {
        Entity self = (Entity) (Object) this;
        return self.level().isClientSide ? ClientImages.nearest(self, self.getX(), self.getY(), z).z : z;
    }
}
