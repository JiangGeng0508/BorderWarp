package com.zinzinc.borderwarp.test;

import com.zinzinc.borderwarp.BorderWarp;
import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.client.ClientImages;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Deterministic packet ordering checks in a real client, with no server entity or outbound movement. */
@EventBusSubscriber(modid = "borderwarp", value = Dist.CLIENT)
public final class ClientEntityPacketRegression {
    private static boolean tested;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (tested || !Boolean.getBoolean("borderwarp.smokeTest")) return;
        var client = Minecraft.getInstance();
        if (client.level == null || client.player == null || client.screen != null || Topology.bounds(client.level) == null) return;
        tested = true;
        Vec3 playerPosition = client.player.position();
        try {
            for (int offset : new int[]{0, 256, -512}) {
                checkInteriorPackets(client, 1, offset);
                checkInteriorPackets(client, -1, offset);
            }
            client.player.setPos(-4, 200, 0);
            checkPacketContinuity(client);
            for (int offset : new int[]{0, 256, -512}) {
                checkNearbyMovement(client, 1, offset);
                checkNearbyMovement(client, -1, offset);
                checkDirectInterpolation(client, EntityType.SHEEP, offset);
                checkDirectInterpolation(client, EntityType.BOAT, offset);
            }
        } finally {
            client.player.setPos(playerPosition);
            ClientImages.updateImages();
        }
        BorderWarp.LOGGER.info("ENTITY PACKETS PASS: interior and nearby X/Z movement in both directions and 3 display frames, rotation-only packets, seam teleports, direct mob/boat interpolation and relative codec continuity");
    }

    private static void checkDirectInterpolation(Minecraft client, EntityType<?> type, int offset) {
        int id = -10002;
        client.player.setPos(125 + offset, 200, 125 + offset);
        client.getConnection().handleAddEntity(new ClientboundAddEntityPacket(id, UUID.randomUUID(),
                127.5, 200, 127.5, 0, 0, type, 0, Vec3.ZERO, 0));
        Entity entity = client.level.getEntity(id);
        try {
            Vec3 position = entity.position(), codec = entity.getPositionCodec().getBase();
            // Sable calls lerpTo directly instead of chaining the packet listener wrapper.
            entity.lerpTo(-127.5, 201, -127.5, 30, 15, 3);
            position(position, entity.position(), "direct interpolation moved current image");
            close(128.5 + offset, entity.lerpTargetX(), "direct interpolation X target");
            close(128.5 + offset, entity.lerpTargetZ(), "direct interpolation Z target");
            close(201, entity.lerpTargetY(), "direct interpolation Y target");
            close(30, entity.lerpTargetYRot(), "direct interpolation yaw");
            close(15, entity.lerpTargetXRot(), "direct interpolation pitch");
            position(codec, entity.getPositionCodec().getBase(), "direct interpolation modified wire codec");
        } finally {
            client.level.removeEntity(id, Entity.RemovalReason.DISCARDED);
        }
    }

    private static void checkNearbyMovement(Minecraft client, int direction, int offset) {
        int id = -10003;
        var bounds = Topology.bounds(client.level);
        var connection = client.getConnection();
        client.player.setPos(125 * direction + offset, 200, 125 * direction + offset);
        connection.handleAddEntity(new ClientboundAddEntityPacket(id, UUID.randomUUID(),
                127.5 * direction, 200, 127.5 * direction, 0, 0, EntityType.SHEEP, 0, Vec3.ZERO, 0));
        Entity mob = client.level.getEntity(id);
        Entity serverMob = EntityType.SHEEP.create(client.level);
        serverMob.setId(id);
        try {
            mob.setNoGravity(true);
            for (int update = 1; update <= 16; update++) {
                double target = (127.5 + update * 0.25) * direction;
                double wire = bounds.wrapX(target);
                if (Math.abs(wire - mob.getPositionCodec().getBase().x) > 8) {
                    serverMob.setPos(wire, 200, wire);
                    connection.handleTeleportEntity(new ClientboundTeleportEntityPacket(serverMob));
                } else {
                    short delta = (short)(1024 * direction);
                    connection.handleMoveEntity(new ClientboundMoveEntityPacket.Pos(id, delta, (short)0, delta, false));
                }
                connection.handleMoveEntity(new ClientboundMoveEntityPacket.Rot(id, (byte)update, (byte)0, false));
                for (int tick = 0; tick < 3; tick++) {
                    ClientImages.updateImages();
                    Vec3 before = mob.position();
                    client.level.tickNonPassenger(mob);
                    if (mob.position().distanceTo(before) > 0.2)
                        throw new AssertionError("nearby mob jumped: " + before + " -> " + mob.position());
                    if (Math.abs(mob.xOld - mob.getX()) > 0.2 || Math.abs(mob.zOld - mob.getZ()) > 0.2)
                        throw new AssertionError("nearby mob render history jumped");
                }
                close(target + offset, mob.getX(), "nearby mob X position");
                close(target + offset, mob.getZ(), "nearby mob Z position");
                close(wire, mob.getPositionCodec().getBase().x, "nearby mob wire codec");
            }
        } finally {
            client.level.removeEntity(id, Entity.RemovalReason.DISCARDED);
        }
    }

    private static void checkInteriorPackets(Minecraft client, int direction, int offset) {
        int id = -10001;
        var connection = client.getConnection();
        client.player.setPos(-64 * direction + offset, 200, -64 * direction + offset);
        connection.handleAddEntity(new ClientboundAddEntityPacket(id, UUID.randomUUID(),
                63.5 * direction, 200, 63.5 * direction, 0, 0, EntityType.SHEEP, 0, Vec3.ZERO, 0));
        Entity mob = client.level.getEntity(id);
        try {
            mob.setNoGravity(true);
            Vec3 initial = mob.position();
            short delta = (short)(4096 * direction);
            connection.handleMoveEntity(new ClientboundMoveEntityPacket.PosRot(id, delta, (short)0, delta, (byte)10, (byte)0, false));
            for (int i = 0; i < 4; i++) {
                ClientImages.updateImages();
                connection.handleMoveEntity(new ClientboundMoveEntityPacket.Rot(id, (byte)(i * 10), (byte)0, false));
                position(initial, mob.position(), "interior entity flashed before interpolation");
                close(64.5 * direction + offset, mob.lerpTargetX(), "interior X target");
                close(64.5 * direction + offset, mob.lerpTargetZ(), "interior Z target");
            }
            for (int i = 0; i < 3; i++) {
                Vec3 before = mob.position();
                client.level.tickNonPassenger(mob);
                if (mob.position().distanceTo(before) > 0.6) throw new AssertionError("interior interpolation jumped: " + before + " -> " + mob.position());
            }
            close(64.5 * direction + offset, mob.getX(), "interior interpolation did not finish");
            close(64.5 * direction + offset, mob.getZ(), "interior Z interpolation did not finish");
            close(64.5 * direction, mob.getPositionCodec().getBase().x, "interior wire codec changed with display frame");
        } finally {
            client.level.removeEntity(id, Entity.RemovalReason.DISCARDED);
        }
    }

    private static void checkPacketContinuity(Minecraft client) {
        int id = -10000;
        var connection = client.getConnection();
        connection.handleAddEntity(new ClientboundAddEntityPacket(id, UUID.randomUUID(),
                123.5, 200, 0, 0, 0, EntityType.SHEEP, 0, Vec3.ZERO, 0));
        Entity mob = client.level.getEntity(id);
        try {
            Vec3 initial = mob.position();
            // The new target is across the player's nearest-image cut while the current position is not.
            // Processing a packet must not move the current/history frame ahead of interpolation.
            connection.handleMoveEntity(new ClientboundMoveEntityPacket.Pos(id, (short)4096, (short)0, (short)0, false));
            position(initial, mob.position(), "position packet moved current image before interpolation");
            close(124.5, mob.lerpTargetX(), "target took the long interpolation route");
            close(123.5, mob.xOld, "packet changed render history");
            close(124.5, mob.getPositionCodec().getBase().x, "relative packet codec was rebased to display coordinates");
            for (int i = 0; i < 4; i++) {
                ClientImages.updateImages();
                connection.handleMoveEntity(new ClientboundMoveEntityPacket.Rot(id, (byte)(i * 10), (byte)0, false));
                position(initial, mob.position(), "rotation packet oscillated between periodic images");
                close(124.5, mob.lerpTargetX(), "rotation packet changed positional target");
            }
            // Absolute server seam update followed by a relative delta must keep the wire codec canonical.
            client.player.setPos(125, 200, 0);
            mob.setPos(127.5, 200, 0);
            mob.setOldPosAndRot();
            initial = mob.position();
            Entity serverMob = EntityType.SHEEP.create(client.level);
            serverMob.setId(id);
            serverMob.setPos(-127.5, 200, 0);
            connection.handleTeleportEntity(new ClientboundTeleportEntityPacket(serverMob));
            position(initial, mob.position(), "absolute seam packet moved current image");
            close(128.5, mob.lerpTargetX(), "absolute seam target");
            close(-127.5, mob.getPositionCodec().getBase().x, "absolute packet codec");
            connection.handleMoveEntity(new ClientboundMoveEntityPacket.Pos(id, (short)1024, (short)0, (short)0, false));
            close(128.75, mob.lerpTargetX(), "relative packet after canonical teleport");
            close(-127.25, mob.getPositionCodec().getBase().x, "relative codec after canonical teleport");
            // Moving the display frame translates history and an in-flight target without touching the codec.
            Vec3 codec = mob.getPositionCodec().getBase();
            ClientImages.shift(mob, 256, -256);
            close(383.5, mob.getX(), "shifted current position");
            close(383.5, mob.xOld, "shifted render history");
            close(384.75, mob.lerpTargetX(), "shifted interpolation target");
            close(-256, mob.lerpTargetZ(), "shifted Z target");
            position(codec, mob.getPositionCodec().getBase(), "image shift modified the wire codec");
        } finally {
            client.level.removeEntity(id, Entity.RemovalReason.DISCARDED);
        }
    }

    private static void position(Vec3 expected, Vec3 actual, String reason) {
        if (expected.distanceTo(actual) > 1e-8) throw new AssertionError(reason + ": " + expected + " -> " + actual);
    }

    private static void close(double expected, double actual, String reason) {
        if (Math.abs(expected - actual) > 1e-8) throw new AssertionError(reason + ": expected=" + expected + ", actual=" + actual);
    }
}
