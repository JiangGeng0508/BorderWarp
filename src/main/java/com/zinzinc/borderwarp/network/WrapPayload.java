package com.zinzinc.borderwarp.network;

import com.zinzinc.borderwarp.BorderWarp;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Sent immediately before the vanilla teleport, so prediction error cannot hide a seam crossing. */
public record WrapPayload(int dx, int dz) implements CustomPacketPayload {
    public static final Type<WrapPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(BorderWarp.MODID, "wrap"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WrapPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> { buffer.writeInt(payload.dx); buffer.writeInt(payload.dz); },
            buffer -> new WrapPayload(buffer.readInt(), buffer.readInt()));
    public static Consumer<WrapPayload> clientHandler = payload -> {};

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
