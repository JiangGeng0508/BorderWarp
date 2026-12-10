package com.zinzinc.borderwarp.world;

import com.zinzinc.borderwarp.BorderWarp;
import com.zinzinc.borderwarp.BoundaryConfig;
import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.compat.SableCoordinates;
import com.zinzinc.borderwarp.network.TopologyPayload;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.dimension.LevelStem;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class WarpServer {
    @SubscribeEvent
    public void starting(ServerAboutToStartEvent event) {
        Topology.setServer(Topology.Settings.DISABLED);
        var overworld = event.getServer().registryAccess().registryOrThrow(Registries.LEVEL_STEM).getOrThrow(LevelStem.OVERWORLD);
        if (!(overworld.generator() instanceof WrappedChunkGenerator) || !BoundaryConfig.ENABLE_CHUNK_WRAPPING.get()) return;
        if (!SableCoordinates.canWrapWorld()) {
            BorderWarp.LOGGER.warn("BorderWarp world wrapping is disabled because Sable plot coordinates could not be safely isolated");
            return;
        }
        // Fail startup on invalid topology rather than modifying an existing save under unintended bounds.
        int half = BoundaryConfig.BOUNDARY_HALF_SIZE.get();
        WrapBounds bounds = new WrapBounds(-half, half, -half, half);
        Set<ResourceLocation> dimensions = BoundaryConfig.DIMENSIONS.get().stream().map(ResourceLocation::parse).collect(Collectors.toSet());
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
        Entity entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel) || entity.isRemoved()) return;
        WrapBounds bounds = Topology.bounds(entity.level(), entity.getX(), entity.getZ());
        if (bounds == null || bounds.contains(entity.getX(), entity.getZ())) return;
        // 正常路径在 setPosRaw 写入前归一；只有其他模组绕过该入口时才会到这里。
        BorderWarp.LOGGER.warn("BorderWarp fallback: {} ({}) bypassed position normalization at [{}, {}, {}]",
                entity.getType(), entity.getUUID(), entity.getX(), entity.getY(), entity.getZ());
        wrapEntity(entity);
    }

    private static void wrapEntity(Entity root) {
        if (!(root.level() instanceof ServerLevel level) || root.isRemoved()) return;
        WrapBounds bounds = Topology.bounds(level, root.getX(), root.getZ());
        if (bounds == null || bounds.contains(root.getX(), root.getZ())) return;
        double dx = bounds.wrapX(root.getX()) - root.getX();
        double dz = bounds.wrapZ(root.getZ()) - root.getZ();
        // 兜底只使用普通坐标写入，保留 UUID、速度、朝向、乘客关系和坠落距离。
        for (Entity entity : root.getSelfAndPassengers().toList()) {
            var velocity = entity.getDeltaMovement();
            float fallDistance = entity.fallDistance;
            entity.setPos(entity.getX() + dx, entity.getY(), entity.getZ() + dz);
            MovementFrames.positionWrapped(entity, (int) dx, (int) dz);
            entity.setDeltaMovement(velocity);
            entity.fallDistance = fallDistance;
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
