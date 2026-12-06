package com.zinzinc.borderwarp.network;

import com.zinzinc.borderwarp.BorderWarp;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Sent after a vehicle wraps; clients refresh images while keeping locally simulated coordinates continuous. */
public record VehicleWarpPayload(int rootId, double dx, double dz) implements CustomPacketPayload {
    public static final Type<VehicleWarpPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(BorderWarp.MODID, "vehicle_warp"));
    public static final StreamCodec<RegistryFriendlyByteBuf, VehicleWarpPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> { buffer.writeInt(payload.rootId); buffer.writeDouble(payload.dx); buffer.writeDouble(payload.dz); },
            buffer -> new VehicleWarpPayload(buffer.readInt(), buffer.readDouble(), buffer.readDouble()));
    // Assigned exclusively by the client entry point; common networking stays safe on dedicated servers.
    public static Consumer<VehicleWarpPayload> clientHandler = ignored -> {};
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
