package com.zinzinc.borderwarp.mixin.client;

import com.zinzinc.borderwarp.client.EntityImageAccess;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(LivingEntity.class)
public abstract class LivingEntityImageMixin implements EntityImageAccess {
    @Shadow protected double lerpX;
    @Shadow protected double lerpZ;
    @Override public void borderwarp$shiftInterpolation(double dx, double dz) { lerpX += dx; lerpZ += dz; }
}
