package com.zinzinc.borderwarp.client;

import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.network.VehicleWarpPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

public final class ClientImages {
    public static void shiftVehicle(VehicleWarpPayload payload) {
        var minecraft = Minecraft.getInstance();
        if (minecraft.level == null || !Double.isFinite(payload.dx()) || !Double.isFinite(payload.dz())) return;
        Entity root = minecraft.level.getEntity(payload.rootId());
        if (root == null) return;
        // The locally simulated riding tree already lives in continuous client coordinates.
        // Applying the canonical server translation here would make the vehicle jump a second time.
        updateImages();
    }

    public static Vec3 nearest(Entity entity, double x, double y, double z) {
        var player = Minecraft.getInstance().player;
        if (player == null || entity == player) return new Vec3(x, y, z);
        return ClientView.image(x, y, z);
    }

    public static void updateImages() {
        var minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null || Topology.bounds(minecraft.level) == null) return;
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (entity == minecraft.player || entity.isPassenger() || entity.hasIndirectPassenger(minecraft.player)) continue;
            var image = Topology.nearest(entity.level(), entity.position(), minecraft.player.position());
            double dx = image.x - entity.getX(), dz = image.z - entity.getZ();
            if (Math.abs(dx) < 0.01 && Math.abs(dz) < 0.01) continue;
            for (Entity member : entity.getSelfAndPassengers().toList()) shift(member, dx, dz);
        }
    }

    public static void shift(Entity entity, double dx, double dz) {
        double targetX = entity.lerpTargetX(), targetY = entity.lerpTargetY(), targetZ = entity.lerpTargetZ();
        float targetYaw = entity.lerpTargetYRot(), targetPitch = entity.lerpTargetXRot();
        entity.setPos(entity.getX() + dx, entity.getY(), entity.getZ() + dz);
        entity.xo += dx; entity.zo += dz; entity.xOld += dx; entity.zOld += dz;
        if (entity instanceof EntityImageAccess image) image.borderwarp$shiftInterpolation(dx, dz);
        else entity.lerpTo(targetX + dx, targetY, targetZ + dz, targetYaw, targetPitch, 0);
    }

    private ClientImages() {}
}
