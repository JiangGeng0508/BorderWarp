package com.zinzinc.borderwarp.world;

import com.zinzinc.borderwarp.BorderWarp;
import com.zinzinc.borderwarp.Config;
import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.network.TopologyPayload;
import com.zinzinc.borderwarp.network.VehicleWarpPayload;
import com.zinzinc.borderwarp.network.WrapPayload;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class WarpServer {
    @SubscribeEvent
    public void starting(ServerStartingEvent event) {
        Topology.setServer(Topology.Settings.DISABLED);
        if (!Config.ENABLED.get()) return;
        // Fail startup on invalid topology rather than modifying an existing save under unintended bounds.
        WrapBounds bounds = new WrapBounds(Config.MIN_X.get(), Config.MAX_X.get(), Config.MIN_Z.get(), Config.MAX_Z.get());
        Set<ResourceLocation> dimensions = Config.DIMENSIONS.get().stream().map(ResourceLocation::parse).collect(Collectors.toSet());
        Topology.setServer(new Topology.Settings(bounds, dimensions));
        BorderWarp.LOGGER.info("BorderWarp active: X [{}, {}), Z [{}, {}), dimensions {}",
                bounds.minX(), bounds.maxX(), bounds.minZ(), bounds.maxZ(), dimensions);
    }

    @SubscribeEvent
    public void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sync(player);
    }

    @SubscribeEvent
    public void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            MirrorChunks.forget(player);
            sync(player);
        }
    }

    @SubscribeEvent
    public void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            MirrorChunks.forget(player);
            sync(player);
        }
    }

    @SubscribeEvent
    public void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) MirrorChunks.forget(player);
    }

    private static void sync(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new TopologyPayload(Topology.server()));
    }

    @SubscribeEvent
    public void entityTick(EntityTickEvent.Post event) {
        wrapEntity(event.getEntity());
    }

    public static void wrapEntity(Entity root) {
        if (!(root.level() instanceof ServerLevel level) || root.isRemoved() || root.isPassenger()) return;
        WrapBounds bounds = Topology.bounds(level);
        if (bounds == null || bounds.contains(root.getX(), root.getZ())) return;
        double dx = bounds.wrapX(root.getX()) - root.getX();
        double dz = bounds.wrapZ(root.getZ()) - root.getZ();
        ChunkPos destination = new ChunkPos(net.minecraft.core.BlockPos.containing(root.getX() + dx, root.getY(), root.getZ() + dz));
        level.getChunkSource().addRegionTicket(TicketType.POST_TELEPORT, destination, 1, root.getId());
        // Translate the entire riding tree without unmounting, replacing, or serializing mod entities.
        for (Entity entity : root.getSelfAndPassengers().toList()) {
            var velocity = entity.getDeltaMovement();
            float fallDistance = entity.fallDistance;
            if (entity instanceof ServerPlayer player) {
                MirrorChunks.rebase(player, (int) dx, (int) dz);
                PacketDistributor.sendToPlayer(player, new WrapPayload((int) dx, (int) dz));
                player.connection.teleport(entity.getX() + dx, entity.getY(), entity.getZ() + dz,
                        entity.getYRot(), entity.getXRot(), RelativeMovement.ROTATION);
                player.connection.resetPosition();
            } else {
                entity.moveTo(entity.getX() + dx, entity.getY(), entity.getZ() + dz, entity.getYRot(), entity.getXRot());
                entity.hasImpulse = true;
            }
            entity.setDeltaMovement(velocity);
            entity.fallDistance = fallDistance;
        }
        if (root.isVehicle()) {
            for (Entity passenger : root.getIndirectPassengers()) {
                if (passenger instanceof ServerPlayer player) {
                    ((VehicleMovementAccess) player.connection).borderwarp$resetVehiclePosition(root);
                    PacketDistributor.sendToPlayer(player, new VehicleWarpPayload(root.getId(), dx, dz));
                }
            }
        }
    }

    @SubscribeEvent
    public void tick(ServerTickEvent.Post event) {
        MirrorChunks.tick(event.getServer());
    }

    @SubscribeEvent
    public void stopped(ServerStoppedEvent event) {
        MirrorChunks.clear();
        Topology.setServer(Topology.Settings.DISABLED);
    }
}
