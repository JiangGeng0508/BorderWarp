package com.zinzinc.borderwarp.mixin;

import com.zinzinc.borderwarp.Topology;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Player.class)
public abstract class PlayerMixin {
    @ModifyVariable(method = "canInteractWithBlock", at = @At("HEAD"), argsOnly = true)
    private BlockPos borderwarp$blockReach(BlockPos pos) {
        Player player = (Player) (Object) this;
        return BlockPos.containing(Topology.nearest(player.level(), Vec3.atLowerCornerOf(pos), player.getEyePosition()));
    }

    @ModifyVariable(method = "canInteractWithEntity(Lnet/minecraft/world/phys/AABB;D)Z", at = @At("HEAD"), argsOnly = true)
    private AABB borderwarp$entityReach(AABB box) {
        Player player = (Player) (Object) this;
        Vec3 center = box.getCenter();
        return box.move(Topology.nearest(player.level(), center, player.getEyePosition()).subtract(center));
    }
}
