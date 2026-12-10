package com.zinzinc.borderwarp.test;

import com.mojang.authlib.GameProfile;
import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.network.WrapPayload;
import com.zinzinc.borderwarp.world.MirrorChunks;
import com.zinzinc.borderwarp.world.MovementFrames;
import com.zinzinc.borderwarp.world.WrapBounds;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("borderwarp")
@PrefixGameTestTemplate(false)
public final class PlayerTeleportTests {
    @GameTest(template = "empty")
    public static void absoluteAndRelativeTeleportsShareOneCoordinateFrame(GameTestHelper helper) throws ReflectiveOperationException {
        var level = helper.getLevel();
        var previous = Topology.server();
        var profile = new GameProfile(UUID.randomUUID(), "teleport-test");
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        var packets = new ArrayList<Packet<?>>();
        var listener = new ServerGamePacketListenerImpl(level.getServer(), connection, player, cookie) {
            @Override public void send(Packet<?> packet) { packets.add(packet); }
        };
        try {
            Topology.setServer(new Topology.Settings(new WrapBounds(-128, 128, -128, 128),
                    Set.of(level.dimension().location())));
            listener.teleport(129, 160, 0, 0, 0);
            checkTeleport(helper, listener, packets, new Vec3(-127, 160, 0), -127, 0, Set.of(), null);

            player.setPos(127, 160, 0);
            level.addNewPlayer(player);
            helper.assertTrue(player.isAddedToLevel(), "Expected a tracked player");
            packets.clear();
            listener.teleport(129, 160, 0, 0, 0);
            checkTeleport(helper, listener, packets, new Vec3(-127, 160, 0), -127, 0, Set.of(), new WrapPayload(-256, 0));

            var relative = Set.of(RelativeMovement.X, RelativeMovement.Y_ROT);
            listener.teleport(-129, 160, 130, 15, 0, relative);
            checkTeleport(helper, listener, packets, new Vec3(127, 160, -126), -2, -126, relative, new WrapPayload(256, -256));

            // A correction within movement validation owns its destination, even if far from the old position.
            try (var frame = MovementFrames.begin(player, player)) {
                listener.teleport(-110, 160, -126, 0, 0);
            }
            checkTeleport(helper, listener, packets, new Vec3(-110, 160, -126), -110, -126, Set.of(), null);
            helper.succeed();
        } finally {
            MirrorChunks.forget(player);
            level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
            channel.finishAndReleaseAll();
            Topology.setServer(previous);
        }
    }

    private static void checkTeleport(GameTestHelper helper, ServerGamePacketListenerImpl listener,
            List<Packet<?>> packets, Vec3 canonical, double wireX, double wireZ, Set<RelativeMovement> relative,
            WrapPayload shift) throws ReflectiveOperationException {
        var packet = packets.stream().filter(ClientboundPlayerPositionPacket.class::isInstance)
                .map(ClientboundPlayerPositionPacket.class::cast).findFirst().orElseThrow();
        helper.assertTrue(packet.getX() == wireX && packet.getZ() == wireZ
                && packet.getRelativeArguments().equals(relative), "Teleport packet is in the wrong coordinate frame");
        helper.assertTrue(wraps(packets).equals(shift == null ? List.of() : List.of(shift)),
                "Teleport must publish at most one frame shift");
        helper.assertTrue(shift == null || wraps(packets.subList(0, packets.indexOf(packet))).equals(List.of(shift)),
                "Frame shift must precede the teleport packet");
        helper.assertTrue(canonical.equals(listener.player.position())
                && canonical.equals(read(listener, "awaitingPositionFromClient")), "Teleport target must be canonical before acknowledgement");
        packets.clear();
        listener.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(packet.getId()));
        helper.assertTrue(canonical.equals(listener.player.position())
                && (double) read(listener, "lastGoodX") == canonical.x && (double) read(listener, "lastGoodZ") == canonical.z
                && read(listener, "awaitingPositionFromClient") == null && wraps(packets).isEmpty(),
                "Acknowledgement must keep the canonical position and leave the frame unchanged");
        packets.clear();
    }

    private static List<WrapPayload> wraps(List<Packet<?>> packets) {
        return packets.stream().filter(ClientboundCustomPayloadPacket.class::isInstance)
                .map(packet -> ((ClientboundCustomPayloadPacket) packet).payload()).filter(WrapPayload.class::isInstance)
                .map(WrapPayload.class::cast).toList();
    }

    private static Object read(ServerGamePacketListenerImpl listener, String fieldName) throws ReflectiveOperationException {
        var field = ServerGamePacketListenerImpl.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        return field.get(listener);
    }
}
