package com.zinzinc.borderwarp;

import com.mojang.logging.LogUtils;
import com.zinzinc.borderwarp.network.TopologyPayload;
import com.zinzinc.borderwarp.network.VehicleWarpPayload;
import com.zinzinc.borderwarp.network.WrapPayload;
import com.zinzinc.borderwarp.world.WarpServer;
import com.zinzinc.borderwarp.world.WrappedChunkGenerator;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.slf4j.Logger;

@Mod(BorderWarp.MODID)
public final class BorderWarp {
    public static final String MODID = "borderwarp";
    public static final ResourceKey<WorldPreset> WRAPPED_WORLD = ResourceKey.create(
            Registries.WORLD_PRESET, ResourceLocation.fromNamespaceAndPath(MODID, "wrapped"));
    public static final Logger LOGGER = LogUtils.getLogger();

    public BorderWarp(IEventBus modBus, ModContainer container) {
        com.zinzinc.borderwarp.compat.SableCoordinates.install();
        container.registerConfig(ModConfig.Type.SERVER, BoundaryConfig.SPEC);
        modBus.addListener((RegisterEvent event) ->
                event.register(Registries.CHUNK_GENERATOR, WRAPPED_WORLD.location(), () -> WrappedChunkGenerator.CODEC));
        modBus.addListener(BorderWarp::registerPayloads);
        NeoForge.EVENT_BUS.register(new WarpServer());
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("4").playToClient(TopologyPayload.TYPE, TopologyPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> Topology.acceptClient(payload)));
        event.registrar("4").playToClient(VehicleWarpPayload.TYPE, VehicleWarpPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> VehicleWarpPayload.clientHandler.accept(payload)));
        event.registrar("4").playToClient(WrapPayload.TYPE, WrapPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> WrapPayload.clientHandler.accept(payload)));
    }
}
