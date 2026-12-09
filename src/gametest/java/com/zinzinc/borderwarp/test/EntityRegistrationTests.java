package com.zinzinc.borderwarp.test;

import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.world.WrapBounds;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("borderwarp")
@PrefixGameTestTemplate(false)
public final class EntityRegistrationTests {
    @GameTest(template = "empty")
    public static void generatedEntitiesNormalizeBeforeRegistration(GameTestHelper helper) {
        check(helper, false);
    }

    @GameTest(template = "empty")
    public static void deserializedEntitiesNormalizeBeforeRegistration(GameTestHelper helper) {
        check(helper, true);
    }

    private static void check(GameTestHelper helper, boolean saved) {
        var previous = Topology.server();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        int x = origin.getX() & ~15, z = origin.getZ() & ~15;
        var bounds = new WrapBounds(x - 128, x + 128, z - 128, z + 128);
        var entity = new RegistrationProbe(helper.getLevel());
        try {
            Topology.setServer(new Topology.Settings(bounds, Set.of(helper.getLevel().dimension().location())));
            entity.setPos(bounds.maxX() + 4.5, 160, bounds.minZ() - 3.5);
            helper.assertTrue(!bounds.contains(entity.getX(), entity.getZ()),
                    "Generation staging must preserve original coordinates");
            if (saved) helper.getLevel().addLegacyChunkEntities(Stream.of(entity));
            else helper.getLevel().addWorldGenChunkEntities(Stream.of(entity));
            helper.assertTrue(entity.canonicalAtRegistration, "Section registration must use canonical coordinates");
            helper.assertTrue(entity.canonicalBeforeAdded,
                    "Normalize before onAddedToLevel can enable synchronous destination loading");
            helper.assertTrue(entity.getX() == bounds.minX() + 4.5 && entity.getZ() == bounds.maxZ() - 3.5,
                    "Generated and saved entities must wrap on both axes");
            helper.succeed();
        } finally { entity.discard(); Topology.setServer(previous); }
    }

    private static final class RegistrationProbe extends ArmorStand {
        boolean canonicalAtRegistration, canonicalBeforeAdded;
        RegistrationProbe(Level level) { super(EntityType.ARMOR_STAND, level); }

        @Override
        public void setLevelCallback(EntityInLevelCallback callback) {
            if (callback != EntityInLevelCallback.NULL) {
                var bounds = Topology.bounds(level());
                canonicalAtRegistration = bounds != null && bounds.contains(getX(), getZ());
            }
            super.setLevelCallback(callback);
        }

        @Override
        public void onAddedToLevel() {
            var bounds = Topology.bounds(level());
            canonicalBeforeAdded = bounds != null && bounds.contains(getX(), getZ());
            super.onAddedToLevel();
        }
    }
}
