package com.zinzinc.borderwarp.test;

import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.mixin.ChunkPacketAccessor;
import com.zinzinc.borderwarp.network.TopologyPayload;
import com.zinzinc.borderwarp.network.VehicleWarpPayload;
import com.zinzinc.borderwarp.network.WrapPayload;
import com.zinzinc.borderwarp.world.WrapBounds;
import io.netty.buffer.Unpooled;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;

@GameTestHolder("borderwarp")
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = "borderwarp")
public final class WarpGameTests {
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void isolateTestWorld(ServerAboutToStartEvent event) {
        // Vanilla deliberately places test structures at random world coordinates.
        // Each test enables its own topology only during its synchronous assertions.
        if (Boolean.getBoolean("neoforge.gameTestServer")) Topology.setServer(Topology.Settings.DISABLED);
    }

    private static void withBounds(GameTestHelper helper, Consumer<WrapBounds> test) {
        var previous = Topology.server();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        int x = (origin.getX() >> 4) << 4, z = (origin.getZ() >> 4) << 4;
        var bounds = new WrapBounds(x - 128, x + 128, z - 128, z + 128);
        try {
            Topology.setServer(new Topology.Settings(bounds, Set.of(helper.getLevel().dimension().location())));
            test.accept(bounds);
            helper.succeed();
        } finally { Topology.setServer(previous); }
    }

    @GameTest(template = "empty")
    public static void blockAccessAndStorage(GameTestHelper helper) {
        withBounds(helper, bounds -> {
            var level = helper.getLevel();
            BlockPos image = new BlockPos(bounds.maxX() + 3, 150, bounds.maxZ() + 5);
            BlockPos real = Topology.canonical(level, image);
            var old = level.getBlockState(real);
            try {
                level.setBlock(image, Blocks.GOLD_BLOCK.defaultBlockState(), 3);
                helper.assertTrue(level.getBlockState(real).is(Blocks.GOLD_BLOCK), "Alias writes must modify canonical storage");
                helper.assertTrue(level.getBlockState(image).is(Blocks.GOLD_BLOCK), "Alias reads must match canonical storage");
                helper.assertTrue(level.getChunkAt(image) == level.getChunkAt(real), "Chunk access must return the same canonical chunk");
            } finally { level.setBlock(real, old, 3); }
        });
    }

    @GameTest(template = "empty")
    public static void blockEntityUsesCanonicalPosition(GameTestHelper helper) {
        withBounds(helper, bounds -> {
            var level = helper.getLevel();
            BlockPos image = new BlockPos(bounds.minX() - 1, 151, bounds.minZ() - 1);
            BlockPos real = Topology.canonical(level, image);
            var old = level.getBlockState(real);
            try {
                level.setBlock(image, Blocks.CHEST.defaultBlockState(), 3);
                var blockEntity = level.getBlockEntity(image);
                helper.assertTrue(blockEntity != null && blockEntity.getBlockPos().equals(real), "Block entity must keep its real position");
                helper.assertTrue(blockEntity == level.getBlockEntity(real), "Alias must not duplicate block entities");
            } finally { level.setBlock(real, old, 3); }
        });
    }

    @GameTest(template = "empty")
    public static void scheduledTicksWrap(GameTestHelper helper) {
        withBounds(helper, bounds -> {
            var level = helper.getLevel();
            BlockPos image = new BlockPos(bounds.maxX() + 1, 152, bounds.minZ() + 1);
            BlockPos real = Topology.canonical(level, image);
            level.getChunkAt(real);
            level.scheduleTick(image, Blocks.STONE, 20);
            helper.assertTrue(level.getBlockTicks().hasScheduledTick(real, Blocks.STONE), "Scheduled block ticks must target real storage");
            helper.assertTrue(!level.getBlockTicks().hasScheduledTick(image, Blocks.STONE), "No tick may be queued in the image chunk");
        });
    }

    @GameTest(template = "empty")
    public static void entityAndPassengersPreserveState(GameTestHelper helper) {
        withBounds(helper, bounds -> {
            var boat = EntityType.BOAT.create(helper.getLevel());
            var passenger = EntityType.ARMOR_STAND.create(helper.getLevel());
            boat.moveTo(bounds.maxX() - 1, 160, bounds.maxZ() - 1);
            passenger.moveTo(boat.position());
            helper.getLevel().addFreshEntity(boat);
            helper.getLevel().addFreshEntity(passenger);
            boat.moveTo(bounds.maxX() + 0.25, 160, bounds.maxZ() + 0.75);
            passenger.moveTo(boat.position());
            passenger.startRiding(boat, true);
            Vec3 velocity = new Vec3(0.5, -0.1, 0.25);
            boat.setDeltaMovement(velocity);
            boat.fallDistance = 7;
            var id = boat.getUUID();
            // 主路径必须在位置写入时完成，无需等待 tick 末尾兜底。
            helper.assertTrue(boat.getX() == bounds.minX() + 0.25 && boat.getZ() == bounds.minZ() + 0.75, "Both axes must wrap together");
            helper.assertTrue(passenger.getVehicle() == boat && boat.getUUID().equals(id), "Riding tree and identity must survive");
            helper.assertTrue(boat.getDeltaMovement().equals(velocity) && boat.fallDistance == 7, "Velocity and fall damage must survive");
            helper.assertTrue(Math.abs(passenger.getX() - boat.getX()) < 2, "Passenger must move with its vehicle");
            passenger.discard(); boat.discard();
        });
    }

    @GameTest(template = "empty")
    public static void reachUsesShortestDistance(GameTestHelper helper) {
        withBounds(helper, bounds -> {
            var player = helper.makeMockPlayer(GameType.SURVIVAL);
            player.moveTo(bounds.maxX() - 0.25, 150, bounds.minZ() + 8.5);
            helper.assertTrue(player.canInteractWithBlock(new BlockPos(bounds.minX(), 151, bounds.minZ() + 8), 0), "Opposite-edge block must be within reach");
            helper.assertTrue(!player.canInteractWithBlock(new BlockPos(bounds.minX() + 64, 151, bounds.minZ() + 8), 0), "Wrapping must not grant extended reach");
        });
    }

    @GameTest(template = "empty")
    public static void packetsRoundTrip(GameTestHelper helper) {
        withBounds(helper, bounds -> {
            var level = helper.getLevel();
            var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
            try {
                var payload = new TopologyPayload(Topology.server());
                TopologyPayload.CODEC.encode(buffer, payload);
                helper.assertTrue(TopologyPayload.CODEC.decode(buffer).equals(payload), "Server settings must survive transport");
                buffer.clear();
                var vehicle = new VehicleWarpPayload(42, -bounds.width(), bounds.depth());
                VehicleWarpPayload.CODEC.encode(buffer, vehicle);
                helper.assertTrue(VehicleWarpPayload.CODEC.decode(buffer).equals(vehicle), "Controlled vehicle translation must survive transport");
                buffer.clear();
                var wrap = new WrapPayload(-bounds.width(), bounds.depth());
                WrapPayload.CODEC.encode(buffer, wrap);
                helper.assertTrue(WrapPayload.CODEC.decode(buffer).equals(wrap), "Seam translation must survive transport");
                buffer.clear();
                var chunk = level.getChunk(bounds.minX() >> 4, bounds.minZ() >> 4);
                var packet = new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null);
                ((ChunkPacketAccessor) packet).borderwarp$setX(bounds.maxX() >> 4);
                ((ChunkPacketAccessor) packet).borderwarp$setZ(bounds.maxZ() >> 4);
                ClientboundLevelChunkWithLightPacket.STREAM_CODEC.encode(buffer, packet);
                var decoded = ClientboundLevelChunkWithLightPacket.STREAM_CODEC.decode(buffer);
                helper.assertTrue(decoded.getX() == bounds.maxX() >> 4 && decoded.getZ() == bounds.maxZ() >> 4, "Vanilla chunk images must use image coordinates");
                helper.assertTrue(chunk.getPos().x == bounds.minX() >> 4, "Sending an image must not mutate storage coordinates");
            } finally { buffer.release(); }
        });
    }

    @GameTest(template = "empty")
    public static void disabledAndUnselectedDimensionAreIdentity(GameTestHelper helper) {
        var previous = Topology.server();
        try {
            var bounds = new WrapBounds(-128, 128, -128, 128);
            var pos = new BlockPos(500, 150, -500);
            Topology.setServer(new Topology.Settings(bounds, Set.of(net.minecraft.resources.ResourceLocation.parse("borderwarp:unselected"))));
            helper.assertTrue(Topology.bounds(helper.getLevel()) == null && Topology.canonical(helper.getLevel(), pos) == pos,
                    "Unselected dimensions must preserve vanilla coordinates");
            Topology.setServer(Topology.Settings.DISABLED);
            helper.assertTrue(Topology.canonical(helper.getLevel(), pos) == pos, "Disabled topology must preserve coordinates");
            helper.succeed();
        } finally { Topology.setServer(previous); }
    }
}
