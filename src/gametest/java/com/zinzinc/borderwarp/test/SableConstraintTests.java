package com.zinzinc.borderwarp.test;

import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.compat.SableCoordinates;
import com.zinzinc.borderwarp.compat.SableWorldAccess;
import com.zinzinc.borderwarp.world.WrapBounds;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

@GameTestHolder("borderwarp")
@PrefixGameTestTemplate(false)
public final class SableConstraintTests {
    @GameTest(template = "empty")
    public static void fixedJointsKeepNativeSpacingAcrossTheSeam(GameTestHelper helper) throws ReflectiveOperationException {
        if (!SableCoordinates.available()) {
            helper.assertTrue(!Boolean.getBoolean("borderwarp.requireSableTest"), "Supported Sable integration is unavailable");
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var previous = Topology.server();
        var bounds = new WrapBounds(-128, 128, -128, 128);
        var bodies = new Object[3];
        var joints = new Object[2];
        var handleClass = Class.forName("dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintHandle");
        var removeJoint = handleClass.getMethod("remove");
        try {
            Topology.setServer(Topology.Settings.DISABLED);
            BlockPos start = helper.absolutePos(new BlockPos(1, 4, 1));
            for (int i = 0; i < bodies.length; i++) {
                BlockPos source = start.east(3 * i);
                level.setBlockAndUpdate(source, Blocks.IRON_BLOCK.defaultBlockState());
                bodies[i] = SableAssemblyTests.assemble(level, source, List.of(source)).sublevel();
            }
            var container = SableWorldAccess.container(level);
            var physics = container.getClass().getMethod("physicsSystem").invoke(container);
            var pipeline = physics.getClass().getMethod("getPipeline").invoke(physics);
            var api = Class.forName("dev.ryanhcode.sable.api.physics.PhysicsPipeline");
            var bodyClass = Class.forName("dev.ryanhcode.sable.api.physics.PhysicsPipelineBody");
            var teleport = api.getMethod("teleport", bodyClass, Vector3dc.class, Quaterniondc.class);
            var addVelocity = api.getMethod("addLinearAndAngularVelocity", bodyClass, Vector3dc.class, Vector3dc.class);
            for (int i = 0; i < bodies.length; i++) {
                teleport.invoke(pipeline, bodies[i], new Vector3d(127.5 - i, 180.5, 0.5), new Quaterniond());
            }
            var configClass = Class.forName("dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintConfiguration");
            var fixedJoint = Class.forName("dev.ryanhcode.sable.api.physics.constraint.FixedConstraintConfiguration")
                    .getConstructor(Vector3dc.class, Vector3dc.class, Quaterniondc.class);
            var addJoint = api.getMethod("addConstraint", bodyClass, bodyClass, configClass);
            for (int i = 0; i < joints.length; i++) {
                Object config = fixedJoint.newInstance(anchor(bodies[i], -0.5), anchor(bodies[i + 1], 0.5), new Quaterniond());
                joints[i] = addJoint.invoke(pipeline, bodies[i], bodies[i + 1], config);
                helper.assertTrue(joints[i] != null && (boolean) handleClass.getMethod("isValid").invoke(joints[i]),
                        "Expected a native fixed joint");
                handleClass.getMethod("setContactsEnabled", boolean.class).invoke(joints[i], false);
            }
            for (Object body : bodies) addVelocity.invoke(pipeline, body, new Vector3d(8, 0, 0), new Vector3d());

            Topology.setServer(new Topology.Settings(bounds, Set.of(level.dimension().location())));
            var step = api.getMethod("physicsTick", double.class);
            var updatePose = physics.getClass().getMethod("updatePose", bodies[0].getClass());
            api.getMethod("prePhysicsTicks").invoke(pipeline);
            boolean crossed = false;
            for (int i = 0; i < 12; i++) {
                step.invoke(pipeline, 0.01);
                for (int j = bodies.length - 1; j >= 0; j--) updatePose.invoke(physics, bodies[j]);
                crossed |= position(bodies[0]).x < 0;
                for (int j = 0; j < joints.length; j++) {
                    var separation = new Vector3d(position(bodies[j])).sub(position(bodies[j + 1]));
                    helper.assertTrue(separation.distance(1, 0, 0) < 0.05,
                            "A native joint was stretched at the seam: " + separation);
                }
            }
            helper.assertTrue(crossed && position(bodies[0]).x > -128 && position(bodies[2]).x < -128,
                    "Expected the group to wrap together and straddle the seam");

            removeJoint.invoke(joints[1]);
            joints[1] = null;
            updatePose.invoke(physics, bodies[2]);
            helper.assertTrue(position(bodies[2]).x > 120 && position(bodies[0]).x < -120,
                    "A detached sublevel must wrap independently");
            helper.succeed();
        } finally {
            try {
                for (Object joint : joints) if (joint != null) removeJoint.invoke(joint);
            } finally {
                Topology.setServer(previous);
            }
        }
    }

    private static Vector3d position(Object body) {
        return SableWorldAccess.position(SableWorldAccess.pose(body));
    }

    private static Vector3d anchor(Object body, double dx) throws ReflectiveOperationException {
        var type = Class.forName("dev.ryanhcode.sable.companion.math.Pose3dc");
        return new Vector3d((Vector3dc) type.getMethod("rotationPoint").invoke(SableWorldAccess.pose(body))).add(dx, 0, 0);
    }
}
