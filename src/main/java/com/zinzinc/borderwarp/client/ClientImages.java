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
        for (Entity entity : root.getSelfAndPassengers().toList()) {
            if (entity == minecraft.player) continue; // The ordered vanilla player teleport already moved this player.
            var velocity = entity.getDeltaMovement();
            entity.moveTo(entity.getX() + payload.dx(), entity.getY(), entity.getZ() + payload.dz(), entity.getYRot(), entity.getXRot());
            entity.setDeltaMovement(velocity);
        }
    }

    public static Vec3 nearest(Entity entity, double x, double y, double z) {
        var player = Minecraft.getInstance().player;
        Vec3 position = new Vec3(x, y, z);
        if (player == null || entity == player || entity.hasIndirectPassenger(player)) return position;
        return Topology.nearest(entity.level(), position, player.position());
    }

    private ClientImages() {}
}
