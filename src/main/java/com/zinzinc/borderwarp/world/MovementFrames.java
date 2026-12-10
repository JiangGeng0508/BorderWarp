package com.zinzinc.borderwarp.world;

import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.network.WrapPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.PacketDistributor;

/** 单个移动包的校验视图。实体存储始终归一，校验用同一连续坐标系，结束后恢复基准。 */
public final class MovementFrames {
    private static final ThreadLocal<Frame> ACTIVE = new ThreadLocal<>();

    public static final class Frame implements AutoCloseable {
        private final Frame previous;
        private final ServerPlayer player;
        private final Entity moving;
        private final double referenceX, referenceZ;
        private double notifiedX, notifiedZ;

        private Frame(ServerPlayer player, Entity moving) {
            this.previous = ACTIVE.get();
            this.player = player;
            this.moving = moving;
            referenceX = moving.getX();
            referenceZ = moving.getZ();
            notifiedX = player.getX();
            notifiedZ = player.getZ();
            ACTIVE.set(this);
        }

        public void commit() {
            WrapBounds bounds = Topology.bounds(player.level());
            if (bounds == null) return;
            int dx = (int) Math.rint(player.getX() - bounds.nearestX(player.getX(), notifiedX));
            int dz = (int) Math.rint(player.getZ() - bounds.nearestZ(player.getZ(), notifiedZ));
            notifyView(player, dx, dz);
            notifiedX = player.getX();
            notifiedZ = player.getZ();
        }

        @Override public void close() {
            try { commit(); } finally {
                if (previous == null) ACTIVE.remove(); else ACTIVE.set(previous);
                // 只在跨过接缝时重设，避免放宽原版同 tick 多包的速度校验。
                WrapBounds bounds = Topology.bounds(player.level());
                if (bounds != null && (Math.abs(moving.getX() - referenceX) > bounds.width() / 2.0
                        || Math.abs(moving.getZ() - referenceZ) > bounds.depth() / 2.0)) {
                    player.connection.resetPosition();
                    ((VehicleMovementAccess) player.connection).borderwarp$resetVehiclePosition(moving);
                }
            }
        }
    }

    public static Frame begin(ServerPlayer player, Entity moving) { return new Frame(player, moving); }

    public static double x(Entity entity, double value) {
        Frame frame = ACTIVE.get();
        WrapBounds bounds = Topology.bounds(entity.level());
        return frame == null || bounds == null ? value : bounds.nearestX(value, frame.referenceX);
    }

    public static double z(Entity entity, double value) {
        Frame frame = ACTIVE.get();
        WrapBounds bounds = Topology.bounds(entity.level());
        return frame == null || bounds == null ? value : bounds.nearestZ(value, frame.referenceZ);
    }

    public static void commit(ServerPlayer player) {
        Frame frame = ACTIVE.get();
        if (frame != null && frame.player == player) frame.commit();
    }

    public static void positionWrapped(Entity entity, int dx, int dz) {
        Frame frame = ACTIVE.get();
        if (frame != null && (entity == frame.player || entity == frame.moving)) return;
        if (entity instanceof ServerPlayer player && player.connection != null && player.isAddedToLevel()) {
            notifyView(player, dx, dz);
            player.connection.resetPosition();
        }
    }

    /**
     * A teleport owns the position packet. Publish its explicit shift before the packet and
     * take its destination as the baseline of any enclosing movement validation.
     */
    public static boolean positionTeleported(ServerPlayer player, int dx, int dz) {
        Frame frame = ACTIVE.get();
        if (frame != null && frame.player == player) {
            frame.notifiedX = player.getX();
            frame.notifiedZ = player.getZ();
        }
        // Login and dimension transfer place the player before adding it to the level.
        if (!player.isAddedToLevel() || (dx == 0 && dz == 0)) return false;
        notifyView(player, dx, dz);
        player.connection.resetPosition();
        return true;
    }

    private static void notifyView(ServerPlayer player, int dx, int dz) {
        if ((dx == 0 && dz == 0) || player.connection == null) return;
        MirrorChunks.rebase(player, dx, dz);
        // 只发送坐标系增量，不调用 teleport，也不创建等待传送确认状态。
        PacketDistributor.sendToPlayer(player, new WrapPayload(dx, dz));
    }

    private MovementFrames() {}
}
