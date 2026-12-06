package com.zinzinc.borderwarp.mixin.client;

import com.zinzinc.borderwarp.client.EntityImageAccess;
import net.minecraft.world.entity.vehicle.Boat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(Boat.class)
public abstract class BoatImageMixin implements EntityImageAccess {
    @Shadow private double lerpX;
    @Shadow private double lerpZ;
    @Override public void borderwarp$shiftInterpolation(double dx, double dz) { lerpX += dx; lerpZ += dz; }
}
