package com.zinzinc.borderwarp.network;

import com.zinzinc.borderwarp.BorderWarp;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** 服务端坐标系增量；客户端仅更新视图偏移，不发送原版传送包或等待传送确认。 */
public record WrapPayload(int dx, int dz) implements CustomPacketPayload {
    public static final Type<WrapPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(BorderWarp.MODID, "wrap"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WrapPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> { buffer.writeInt(payload.dx); buffer.writeInt(payload.dz); },
            buffer -> new WrapPayload(buffer.readInt(), buffer.readInt()));
    public static Consumer<WrapPayload> clientHandler = payload -> {};

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
