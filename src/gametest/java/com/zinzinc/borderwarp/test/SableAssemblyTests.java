package com.zinzinc.borderwarp.test;

import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.compat.SableCoordinates;
import com.zinzinc.borderwarp.world.WrapBounds;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("borderwarp")
@PrefixGameTestTemplate(false)
public final class SableAssemblyTests {
    public record Assembly(Object sublevel, Object plot, BlockPos destination) {}

    public static Assembly assemble(ServerLevel level, BlockPos source, List<BlockPos> blocks) throws ReflectiveOperationException {
        var boxType = Class.forName("dev.ryanhcode.sable.companion.math.BoundingBox3ic");
        int maxX = blocks.stream().mapToInt(BlockPos::getX).max().orElseThrow();
        int maxY = blocks.stream().mapToInt(BlockPos::getY).max().orElseThrow();
        int maxZ = blocks.stream().mapToInt(BlockPos::getZ).max().orElseThrow();
        var box = Class.forName("dev.ryanhcode.sable.companion.math.BoundingBox3i")
                .getConstructor(int.class, int.class, int.class, int.class, int.class, int.class)
                .newInstance(source.getX(), source.getY(), source.getZ(), maxX, maxY, maxZ);
        Object sublevel = Class.forName("dev.ryanhcode.sable.api.SubLevelAssemblyHelper")
                .getMethod("assembleBlocks", ServerLevel.class, BlockPos.class, Iterable.class, boxType)
                .invoke(null, level, source, blocks, box);
        Object plot = sublevel.getClass().getMethod("getPlot").invoke(sublevel);
        return new Assembly(sublevel, plot, (BlockPos) plot.getClass().getMethod("getCenterBlock").invoke(plot));
    }

    @GameTest(template = "empty")
    public static void assembledBlocksStayInPlot(GameTestHelper helper) throws ReflectiveOperationException {
        if (!SableCoordinates.available()) {
            helper.assertTrue(!Boolean.getBoolean("borderwarp.requireSableTest"), "Supported Sable integration is unavailable");
            com.zinzinc.borderwarp.BorderWarp.LOGGER.info("SABLE ASSEMBLY SKIP: Sable integration is unavailable");
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var previous = Topology.server();
        BlockPos source = helper.absolutePos(new BlockPos(1, 3, 1));
        int x = (source.getX() >> 4) << 4, z = (source.getZ() >> 4) << 4;
        var bounds = new WrapBounds(x - 256, x, z - 128, z + 128);
        var settings = new Topology.Settings(bounds, Set.of(level.dimension().location()));
        var isPhysicsChunkLoaded = Class.forName("dev.ryanhcode.sable.sublevel.system.ticket.PhysicsChunkTicketManager")
                .getMethod("isChunkLoadedEnough", ServerLevel.class, int.class, int.class);
        int chunkX = x >> 4, chunkZ = z >> 4;
        int sourceChunkX = bounds.chunkX(chunkX);
        try {
            // Vanilla can keep a full chunk outside the seam for generation or tracking.
            // Sable's accelerated lookup must still assemble from the canonical chunk.
            Topology.setServer(Topology.Settings.DISABLED);
            level.setBlock(source, Blocks.STONE.defaultBlockState(), 3);
            var outsideChunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
            helper.assertTrue(outsideChunk != null && outsideChunk.getBlockState(source).is(Blocks.STONE),
                    "The outside chunk must be visible before wrapping is enabled");
            helper.assertTrue((boolean) isPhysicsChunkLoaded.invoke(null, level, chunkX, chunkZ)
                            && !(boolean) isPhysicsChunkLoaded.invoke(null, level, sourceChunkX, chunkZ),
                    "Only the image chunk should be independently ticking");
            Topology.setServer(settings);
            level.setBlock(source, Blocks.GOLD_BLOCK.defaultBlockState(), 3);
            BlockPos chestSource = source.east();
            level.setBlock(chestSource, Blocks.CHEST.defaultBlockState(), 3);
            ((net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(chestSource))
                    .setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 7));
            helper.assertTrue((boolean) isPhysicsChunkLoaded.invoke(null, level, sourceChunkX, chunkZ),
                    "Sable physics must use the ticking image once canonical terrain is loaded");
            var assembly = assemble(level, source, List.of(source, chestSource));
            BlockPos destination = assembly.destination();
            helper.assertTrue(level.getBlockState(source).isAir(), "Assembly must clear the source");
            helper.assertTrue(outsideChunk.getBlockState(source).is(Blocks.STONE),
                    "Assembly must leave the noncanonical chunk alone");
            helper.assertTrue(level.getBlockState(destination).is(Blocks.GOLD_BLOCK),
                    "Assembled gold block vanished from Sable plot at " + destination);
            helper.assertTrue(Topology.canonical(level, destination).equals(destination),
                    "Sable plot storage must not alias ordinary terrain");
            var chunk = level.getChunk(destination);
            helper.assertTrue(chunk.getPos().equals(new net.minecraft.world.level.ChunkPos(destination)),
                    "Sable chunk lookup must preserve the plot coordinates");
            helper.assertTrue(chunk.getBlockState(destination).is(Blocks.GOLD_BLOCK), "Plot chunk must actually store the block");
            var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(destination.east());
            helper.assertTrue(chest != null && chest.getBlockPos().equals(destination.east())
                    && chest.getItem(0).is(net.minecraft.world.item.Items.DIAMOND) && chest.getItem(0).getCount() == 7,
                    "Assembly must preserve chest coordinates and inventory");
            helper.assertTrue(level.getBlockState(chestSource).isAir(), "Assembly must clear the original chest");
            helper.assertTrue(level.getBlockEntity(chestSource) == null,
                    "Assembly must remove the block entity from the canonical source");
            level.scheduleTick(destination, Blocks.GOLD_BLOCK, 10);
            helper.assertTrue(level.getBlockTicks().hasScheduledTick(destination, Blocks.GOLD_BLOCK),
                    "Scheduled ticks must retain plot coordinates");
            var alias = new BlockPos(bounds.blockX(destination.getX()), destination.getY(), bounds.blockZ(destination.getZ()));
            var terrain = level.getBlockState(alias);
            level.setBlock(destination, Blocks.DIAMOND_BLOCK.defaultBlockState(), 3);
            helper.assertTrue(level.getBlockState(destination).is(Blocks.DIAMOND_BLOCK) && level.getBlockState(alias).equals(terrain),
                    "Editing a plot must not change aliased terrain");
            // Real native pose round-trip: move across a corner with non-zero velocity.
            Object container = com.zinzinc.borderwarp.compat.SableWorldAccess.container(level);
            Object physics = container.getClass().getMethod("physicsSystem").invoke(container);
            Object pipeline = physics.getClass().getMethod("getPipeline").invoke(physics);
            var bodyType = Class.forName("dev.ryanhcode.sable.api.physics.PhysicsPipelineBody");
            var api = Class.forName("dev.ryanhcode.sable.api.physics.PhysicsPipeline");
            var velocity = new org.joml.Vector3d(2, 0, 3);
            api.getMethod("resetVelocity", bodyType).invoke(pipeline, assembly.sublevel());
            api.getMethod("addLinearAndAngularVelocity", bodyType, org.joml.Vector3dc.class, org.joml.Vector3dc.class)
                    .invoke(pipeline, assembly.sublevel(), velocity, new org.joml.Vector3d());
            api.getMethod("teleport", bodyType, org.joml.Vector3dc.class, org.joml.Quaterniondc.class)
                    .invoke(pipeline, assembly.sublevel(), new org.joml.Vector3d(bounds.maxX() + 2.5, 180, bounds.minZ() - 3.5), new org.joml.Quaterniond());
            physics.getClass().getMethod("updatePose", assembly.sublevel().getClass()).invoke(physics, assembly.sublevel());
            var pose = com.zinzinc.borderwarp.compat.SableWorldAccess.position(com.zinzinc.borderwarp.compat.SableWorldAccess.pose(assembly.sublevel()));
            // GameTest structures can be millions of blocks away; Rapier's native float
            // round-trip loses sub-block precision there. The client test uses +/-128.
            helper.assertTrue(bounds.contains(pose.x, pose.z)
                    && Math.abs(pose.x - (bounds.minX() + 2.5)) < 2 && Math.abs(pose.z - (bounds.maxZ() - 3.5)) < 2,
                    "Native Sable body must wrap both axes at a corner, got " + pose + " within " + bounds);
            var actualVelocity = (org.joml.Vector3d) api.getMethod("getLinearVelocity", bodyType, org.joml.Vector3d.class)
                    .invoke(pipeline, assembly.sublevel(), new org.joml.Vector3d());
            helper.assertTrue(actualVelocity.distance(velocity) < 0.001, "Wrapping must preserve native linear velocity");
            helper.succeed();
        } finally { Topology.setServer(previous); }
    }
}
