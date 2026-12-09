package com.zinzinc.borderwarp.test;

import com.zinzinc.borderwarp.BorderWarp;
import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.world.WrapBounds;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Opt-in fixture for a disposable development world, excluded from the distributable jar. */
@EventBusSubscriber(modid = "borderwarp")
public final class WarpSmokeFixture {
    private static ServerPlayer subject;
    private static boolean broken, crossed, boatCrossed;
    private static int boatDelay;
    private static net.minecraft.world.entity.vehicle.Boat boat;
    private static net.minecraft.world.entity.animal.Sheep walker;
    public static volatile int walkerId = -1;
    public static double walkerX = 128, walkerY = 151, walkerZ = 4;
    public static int walkerAxisX = 1, walkerAxisZ;
    public static volatile boolean traversal;

    public static void prepareTraversal(int dx, int dz) {
        // Each route starts with a registered fixture at its own initial placement.
        // Reusing an entity from a previously unloaded setup can leave a stale reference.
        if (walker != null) walker.discard();
        var level = subject.serverLevel();
        walker = EntityType.SHEEP.create(level);
        walker.setNoAi(true); walker.setNoGravity(true);
        walker.setColor(net.minecraft.world.item.DyeColor.RED);
        walker.setPos(subject.getX() + dx * 5 - dz * 8, 180, subject.getZ() + dz * 5 + dx * 8);
        if (!level.addFreshEntity(walker)) throw new AssertionError("Traversal fixture registration failed");
        walkerId = walker.getId();
        walkerAxisX = dx; walkerAxisZ = dz; walkerY = 180; traversal = true;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void configure(ServerAboutToStartEvent event) {
        if (Boolean.getBoolean("borderwarp.smokeTest") || Boolean.getBoolean("borderwarp.voxySmoke")) {
            Topology.setServer(new Topology.Settings(new WrapBounds(-128, 128, -128, 128),
                    Set.of(net.minecraft.world.level.Level.OVERWORLD.location())));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!Boolean.getBoolean("borderwarp.smokeTest") && !Boolean.getBoolean("borderwarp.voxySmoke")) return;
        if (Boolean.getBoolean("borderwarp.sableAssemblyTest")) return;
        subject = (ServerPlayer) event.getEntity();
        var level = subject.serverLevel();
        for (int x = 112; x < 144; x++) for (int z = -8; z <= 8; z++) {
            for (int y = 151; y <= 156; y++) level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 2);
            level.setBlock(new BlockPos(x, 150, z),
                    (x < 128 ? Blocks.LIGHT_BLUE_CONCRETE : Blocks.LIME_CONCRETE).defaultBlockState(), 2);
        }
        level.setBlock(new BlockPos(-128, 151, 0), Blocks.GOLD_BLOCK.defaultBlockState(), 2);
        level.setBlock(new BlockPos(-126, 151, 3), Blocks.CHEST.defaultBlockState(), 2);
        for (int y = 151; y < 156; y++) level.setBlock(new BlockPos(-123, y, 5), Blocks.MAGENTA_CONCRETE.defaultBlockState(), 2);
        var sheep = EntityType.SHEEP.create(level);
        sheep.moveTo(-124, 151, -3);
        sheep.setNoAi(true);
        level.addFreshEntity(sheep);
        walker = EntityType.SHEEP.create(level);
        walker.setNoAi(true);
        walker.setNoGravity(true);
        walker.setColor(net.minecraft.world.item.DyeColor.RED);
        walker.moveTo(-127, 151, 4);
        level.addFreshEntity(walker);
        walkerId = walker.getId();
        subject.setGameMode(GameType.CREATIVE);
        subject.teleportTo(level, 125.5, 151, 0.5, -90, 12);
        BorderWarp.LOGGER.info("SMOKE fixture ready, seam at X=128 / X=-128");
    }

    @SubscribeEvent
    public static void verify(ServerTickEvent.Post event) {
        if (subject == null || subject.isRemoved()) return;
        if (walker != null && !walker.isRemoved()) {
            double phase = subject.level().getGameTime() * 0.12;
            var bounds = Topology.bounds(subject.level());
            // Keep the moving sheep beside the flight line so entity pushing cannot bend it.
            double x = traversal ? subject.getX() + walkerAxisX * 5 - walkerAxisZ * (8 + Math.sin(phase))
                    : walkerX + walkerAxisX * Math.sin(phase) * 3;
            double z = traversal ? subject.getZ() + walkerAxisZ * 5 + walkerAxisX * (8 + Math.sin(phase))
                    : walkerZ + walkerAxisZ * Math.sin(phase + 0.7) * 3;
            walker.setPos(bounds.wrapX(x), walkerY, bounds.wrapZ(z));
            if (traversal && subject.level().getGameTime() % 100 == 0)
                BorderWarp.LOGGER.info("TRAVERSE FIXTURE: player={}, mob={}, id={}, registered={}",
                        subject.position(), walker.position(), walker.getId(), subject.serverLevel().getEntity(walker.getId()) == walker);
        }
        if (!broken && subject.level().getBlockState(new BlockPos(-128, 151, 0)).isAir()) {
            broken = true;
            BorderWarp.LOGGER.info("SMOKE SERVER PASS: interaction modified the canonical opposite-edge block");
        }
        if (!crossed && subject.getX() < -120) {
            crossed = true;
            BorderWarp.LOGGER.info("SMOKE SERVER PASS: movement wrapped to {} with velocity {}", subject.position(), subject.getDeltaMovement());
            try {
                var pending = net.minecraft.server.network.ServerGamePacketListenerImpl.class.getDeclaredField("awaitingPositionFromClient");
                pending.setAccessible(true);
                if (pending.get(subject.connection) != null) throw new AssertionError("Wrapping must not create teleport acknowledgement state");
                BorderWarp.LOGGER.info("SMOKE SERVER PASS: seam crossing has no pending teleport acknowledgement");
            } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
        }
        if (!Boolean.getBoolean("borderwarp.voxySmoke") && !Boolean.getBoolean("borderwarp.traversalTest")
                && !Boolean.getBoolean("borderwarp.chunkLoadingTest")
                && crossed && boat == null && ++boatDelay == 140) {
            var level = subject.serverLevel();
            for (int x = 112; x < 144; x++) for (int z = -2; z <= 2; z++) {
                level.setBlock(new BlockPos(x, 150, z), Blocks.WATER.defaultBlockState(), 3);
                level.setBlock(new BlockPos(x, 149, z), Blocks.STONE.defaultBlockState(), 2);
            }
            boat = EntityType.BOAT.create(level);
            boat.moveTo(125, 151, 0.5, -90, 0);
            level.addFreshEntity(boat);
            subject.teleportTo(level, 125, 151, 0.5, -90, 10);
            subject.startRiding(boat, true);
            BorderWarp.LOGGER.info("SMOKE boat ready");
        }
        if (boat != null && !boatCrossed && boat.getX() < -120) {
            boatCrossed = true;
            BorderWarp.LOGGER.info("SMOKE SERVER {}: boat crossed with passenger attached={}",
                    subject.getVehicle() == boat ? "PASS" : "FAIL", subject.getVehicle() == boat);
        }
    }
}
