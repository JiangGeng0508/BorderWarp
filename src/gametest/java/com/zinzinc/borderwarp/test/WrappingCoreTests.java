package com.zinzinc.borderwarp.test;

import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.world.ChunkImages;
import com.zinzinc.borderwarp.world.WrapBounds;
import com.zinzinc.borderwarp.world.WarpServer;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("borderwarp")
@PrefixGameTestTemplate(false)
public final class WrappingCoreTests {
    private static void bounded(GameTestHelper helper, Consumer<WrapBounds> test) {
        var previous = Topology.server();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        int x = origin.getX() & ~15, z = origin.getZ() & ~15;
        var bounds = new WrapBounds(x - 128, x + 128, z - 128, z + 128);
        try {
            Topology.setServer(new Topology.Settings(bounds, Set.of(helper.getLevel().dimension().location())));
            test.accept(bounds);
            helper.succeed();
        } finally { Topology.setServer(previous); }
    }

    @GameTest(template = "empty")
    public static void positionIsCanonicalBeforeTick(GameTestHelper helper) {
        bounded(helper, bounds -> {
            var entity = EntityType.ARMOR_STAND.create(helper.getLevel());
            entity.setPos(bounds.minX() + 8, 153.75, bounds.minZ() + 8);
            helper.getLevel().addFreshEntity(entity);
            var velocity = new Vec3(0.4, -0.2, 0.7);
            entity.setDeltaMovement(velocity);
            entity.fallDistance = 8;
            // 不调用 tick 或 WarpServer.wrapEntity，直接证明主路径。
            entity.setPos(bounds.maxX() + bounds.width() * 3.0 + 0.25, 153.75, bounds.minZ() - 0.5);
            helper.assertTrue(entity.getX() == bounds.minX() + 0.25 && entity.getZ() == bounds.maxZ() - 0.5,
                    "Immediate position write must normalize both axes and multiple periods");
            helper.assertTrue(entity.getY() == 153.75 && entity.getDeltaMovement().equals(velocity) && entity.fallDistance == 8,
                    "Y, velocity and fall distance must be untouched");
            helper.assertTrue(entity.chunkPosition().x == bounds.minX() >> 4
                    && entity.getBoundingBox().getCenter().x == entity.getX(), "Chunk position and bounding box must agree");
            entity.xOld = entity.xo = bounds.maxX() - 0.25;
            entity.setPos(bounds.maxX() + 0.25, entity.getY(), entity.getZ());
            double previous = entity.xOld;
            entity.setPos(bounds.maxX() + 0.25, entity.getY(), entity.getZ());
            helper.assertTrue(entity.xOld == previous && Math.abs(entity.getX() - entity.xOld) < 1,
                    "Repeated writes in one coordinate view must not shift history twice");
            entity.discard();
        });
    }

    @GameTest(template = "empty")
    public static void registeredEntityStillWrapsAfterTrackingEnds(GameTestHelper helper) {
        bounded(helper, bounds -> {
            var entity = EntityType.ARMOR_STAND.create(helper.getLevel());
            entity.setPos(bounds.maxX() - 0.5, 160, bounds.maxZ() - 0.5);
            helper.getLevel().addFreshEntity(entity);
            try {
                // NeoForge clears this flag on tracking end, before the entity is removed
                // from the persistent section manager. It is not a registration test.
                entity.onRemovedFromLevel();
                entity.setPos(bounds.maxX() + 0.5, 160, bounds.maxZ() + 0.5);
                helper.assertTrue(entity.getX() == bounds.minX() + 0.5 && entity.getZ() == bounds.minZ() + 0.5,
                        "Registered entities must normalize immediately even after tracking clears the added flag");
                helper.assertTrue(entity.getBoundingBox().getCenter().x == entity.getX(), "Bounds must match the canonical position");
            } finally { entity.discard(); }
        });
    }

    @GameTest(template = "empty")
    public static void generationStagingKeepsItsCoordinates(GameTestHelper helper) {
        bounded(helper, bounds -> {
            var entity = EntityType.SHEEP.create(helper.getLevel());
            entity.moveTo(bounds.maxX() + 1.5, 160, bounds.maxZ() + 2.5);
            helper.assertTrue(entity.getX() == bounds.maxX() + 1.5, "Generation staging must keep worldgen-local coordinates");
            helper.getLevel().addFreshEntity(entity);
            helper.assertTrue(entity.getX() == bounds.minX() + 1.5 && entity.getZ() == bounds.minZ() + 2.5,
                    "A normal entity must be normalized before registration");
            entity.discard();
        });
    }

    @GameTest(template = "empty")
    public static void cacheAndFutureUseCanonicalIdentity(GameTestHelper helper) {
        bounded(helper, bounds -> {
            var cache = helper.getLevel().getChunkSource();
            int x = bounds.minX() >> 4, z = bounds.minZ() >> 4;
            var real = cache.getChunk(x, z, ChunkStatus.FULL, true);
            int imageX = bounds.maxX() >> 4, imageZ = bounds.maxZ() >> 4;
            helper.assertTrue(cache.getChunk(imageX, imageZ, ChunkStatus.FULL, true) == real, "Direct cache lookup must reuse canonical chunk");
            helper.assertTrue(cache.getChunkNow(imageX, imageZ) == real, "Nonblocking lookup must use canonical coordinates");
            helper.assertTrue(cache.getChunkFuture(imageX, imageZ, ChunkStatus.FULL, true).join().orElse(null) == real,
                    "Future lookup must reuse canonical chunk");
            helper.assertTrue(real.getPos().equals(new ChunkPos(x, z)), "Aliasing must never mutate chunk identity");
        });
    }

    @GameTest(template = "empty")
    public static void collisionShapesAppearAtAllImages(GameTestHelper helper) {
        bounded(helper, bounds -> {
            var level = helper.getLevel();
            // 四条边与四角，既覆盖正向也覆盖负向；实心方块与半砖验证形状位置。
            int[][] images = {
                    {bounds.maxX(), bounds.minZ() + 8}, {bounds.minX() - 1, bounds.minZ() + 8},
                    {bounds.minX() + 8, bounds.maxZ()}, {bounds.minX() + 8, bounds.minZ() - 1},
                    {bounds.maxX(), bounds.maxZ()}, {bounds.maxX(), bounds.minZ() - 1},
                    {bounds.minX() - 1, bounds.maxZ()}, {bounds.minX() - 1, bounds.minZ() - 1}};
            for (int[] image : images) {
                BlockPos pos = new BlockPos(image[0], 160, image[1]);
                BlockPos real = Topology.canonical(level, pos);
                var old = level.getBlockState(real);
                try {
                    level.setBlock(real, Blocks.STONE_SLAB.defaultBlockState(), 3);
                    AABB lowerHalf = new AABB(pos.getX() + 0.1, 160.1, pos.getZ() + 0.1, pos.getX() + 0.9, 160.4, pos.getZ() + 0.9);
                    var shapes = level.getBlockCollisions(null, lowerHalf).iterator();
                    helper.assertTrue(shapes.hasNext(), "Opposite-side block must collide at image " + pos);
                    AABB shape = shapes.next().bounds();
                    helper.assertTrue(shape.minX == pos.getX() && shape.minZ == pos.getZ() && shape.maxY == 160.5,
                            "Shape must use image coordinates and preserve slab geometry");
                    helper.assertTrue(!level.getBlockCollisions(null, lowerHalf.move(0, 0.6, 0)).iterator().hasNext(),
                            "Empty upper half must remain passable");
                } finally { level.setBlock(real, old, 3); }
            }
        });
    }

    @GameTest(template = "empty")
    public static void movementStopsAtOppositeWall(GameTestHelper helper) {
        bounded(helper, bounds -> {
            var level = helper.getLevel();
            BlockPos lower = new BlockPos(bounds.minX(), 160, bounds.minZ() + 8);
            BlockPos upper = lower.above();
            var oldLower = level.getBlockState(lower);
            var oldUpper = level.getBlockState(upper);
            var entity = EntityType.ARMOR_STAND.create(level);
            try {
                level.setBlock(lower, Blocks.STONE.defaultBlockState(), 3);
                level.setBlock(upper, Blocks.STONE.defaultBlockState(), 3);
                entity.setPos(bounds.maxX() - 0.75, 160, lower.getZ() + 0.5);
                level.addFreshEntity(entity);
                entity.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(1, 0, 0));
                helper.assertTrue(entity.horizontalCollision && entity.getX() < bounds.maxX(),
                        "Real movement must stop at a wall stored on the opposite side");
                helper.assertTrue(Math.abs(entity.getBoundingBox().maxX - bounds.maxX()) < 0.0001,
                        "Collision must stop at the seam, not at a world-period distance");
                level.setBlock(lower, Blocks.AIR.defaultBlockState(), 3);
                level.setBlock(upper, Blocks.AIR.defaultBlockState(), 3);
                entity.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(1, 0, 0));
                helper.assertTrue(entity.getX() < bounds.minX() + 2, "Removing the opposite wall must allow immediate wrapping");
            } finally {
                entity.discard();
                level.setBlock(lower, oldLower, 3);
                level.setBlock(upper, oldUpper, 3);
            }
        });
    }

    @GameTest(template = "empty")
    public static void navigationReadsOppositeTerrain(GameTestHelper helper) {
        bounded(helper, bounds -> {
            var level = helper.getLevel();
            BlockPos image = new BlockPos(bounds.maxX() + 1, 160, bounds.maxZ() + 2);
            BlockPos real = Topology.canonical(level, image);
            var old = level.getBlockState(real);
            try {
                level.setBlock(real, Blocks.CHEST.defaultBlockState(), 3);
                var region = new PathNavigationRegion(level, image.offset(-4, -4, -4), image.offset(4, 4, 4));
                helper.assertTrue(region.getChunkForCollisions(image.getX() >> 4, image.getZ() >> 4) == level.getChunkAt(real),
                        "Navigation must return real ChunkAccess, not EmptyLevelChunk");
                helper.assertTrue(region.getBlockState(image).is(Blocks.CHEST), "Navigation must see opposite terrain");
                helper.assertTrue(region.getBlockEntity(image) == level.getBlockEntity(real), "Navigation block entities must use canonical keys");
                helper.assertTrue(region.getBlockCollisions(null, new AABB(image).deflate(0.1)).iterator().hasNext(),
                        "Navigation collision queries must use the same opposite chunk as scalar terrain reads");
            } finally { level.setBlock(real, old, 3); }
        });
    }

    @GameTest(template = "empty")
    public static void outsideTerrainSaveIsRejected(GameTestHelper helper) {
        bounded(helper, bounds -> {
            var level = helper.getLevel();
            var pos = new ChunkPos(bounds.maxX() >> 4, bounds.maxZ() >> 4);
            try {
                var save = net.minecraft.server.level.ChunkMap.class.getDeclaredMethod("save", ChunkAccess.class);
                save.setAccessible(true);
                // FULL 区块作为反例：没有存盘拦截时，即使 EMPTY ProtoChunk 被原版跳过，它仍会写盘。
                for (ChunkAccess outside : new ChunkAccess[]{
                        new ProtoChunk(pos, UpgradeData.EMPTY, level, level.registryAccess().registryOrThrow(Registries.BIOME), null),
                        new LevelChunk(level, pos)}) {
                    outside.setUnsaved(true);
                    helper.assertTrue(Boolean.FALSE.equals(save.invoke(level.getChunkSource().chunkMap, outside)),
                            "Out-of-bounds proto/full terrain must never be saved");
                    helper.assertTrue(!outside.isUnsaved(), "Rejected transient chunks must not retry saving forever");
                }
            } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
        });
    }

    @GameTest(template = "empty")
    public static void postTickRepairsBypassedPositionWrite(GameTestHelper helper) {
        bounded(helper, bounds -> {
            var entity = EntityType.ARMOR_STAND.create(helper.getLevel());
            entity.setPos(bounds.minX() + 1, 160, bounds.minZ() + 1);
            helper.getLevel().addFreshEntity(entity);
            var velocity = new Vec3(0.5, -0.25, 0.75);
            entity.setDeltaMovement(velocity);
            entity.fallDistance = 4;
            try {
                // 故意绕过 setPosRaw，确认回退检测可实际触发。本测试应产生一条 fallback WARN。
                var position = net.minecraft.world.entity.Entity.class.getDeclaredField("position");
                position.setAccessible(true);
                position.set(entity, new Vec3(bounds.maxX() + 1, 160, bounds.maxZ() + 1));
                var listener = new WarpServer();
                listener.entityTick(new net.neoforged.neoforge.event.tick.EntityTickEvent.Post(entity));
                helper.assertTrue(entity.getX() == bounds.minX() + 1 && entity.getZ() == bounds.minZ() + 1,
                        "Post tick must repair a bypassed write");
                helper.assertTrue(entity.getDeltaMovement().equals(velocity) && entity.fallDistance == 4 && entity.getY() == 160,
                        "Fallback must preserve physical state");
                listener.entityTick(new net.neoforged.neoforge.event.tick.EntityTickEvent.Post(entity));
                helper.assertTrue(entity.getX() == bounds.minX() + 1, "A repaired entity must not wrap again");
            } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
            finally { entity.discard(); }
        });
    }

    @GameTest(template = "empty")
    public static void imageQueueCoversEveryCorner(GameTestHelper helper) {
        var bounds = new WrapBounds(-128, 128, -128, 128);
        for (int x : new int[]{-8, 7}) for (int z : new int[]{-8, 7}) {
            var center = new ChunkPos(x, z);
            var images = ChunkImages.around(bounds, center, 3);
            helper.assertTrue(images.size() == new HashSet<>(images).size(), "Images must not be duplicated");
            int cornerX = x < 0 ? -9 : 8, cornerZ = z < 0 ? -9 : 8;
            helper.assertTrue(images.contains(new ChunkPos(cornerX, cornerZ)), "Diagonal opposite corner must be queued");
            helper.assertTrue(images.stream().noneMatch(pos -> bounds.containsChunk(pos.x, pos.z)), "Queue must contain only images");
        }
        helper.assertTrue(ChunkImages.around(new WrapBounds(-10000, 10000, -10000, 10000), new ChunkPos(0, 0), 8).isEmpty(),
                "Interior players must not queue opposite chunks");
        helper.succeed();
    }
}
