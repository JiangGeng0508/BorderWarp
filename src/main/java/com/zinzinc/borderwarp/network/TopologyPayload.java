package com.zinzinc.borderwarp.network;

import com.zinzinc.borderwarp.BorderWarp;
import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.world.WrapBounds;
import java.util.HashSet;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record TopologyPayload(Topology.Settings settings) implements CustomPacketPayload {
    public static final Type<TopologyPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(BorderWarp.MODID, "topology"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TopologyPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> {
                WrapBounds bounds = payload.settings.bounds();
                buffer.writeBoolean(bounds != null);
                if (bounds != null) {
                    buffer.writeInt(bounds.minX()); buffer.writeInt(bounds.maxX());
                    buffer.writeInt(bounds.minZ()); buffer.writeInt(bounds.maxZ());
                    buffer.writeCollection(payload.settings.dimensions(), (buf, id) -> buf.writeResourceLocation(id));
                }
            }, buffer -> {
                if (!buffer.readBoolean()) return new TopologyPayload(Topology.Settings.DISABLED);
                WrapBounds bounds = new WrapBounds(buffer.readInt(), buffer.readInt(), buffer.readInt(), buffer.readInt());
                int count = buffer.readVarInt();
                if (count < 0 || count > 1024) throw new IllegalArgumentException("Invalid BorderWarp dimension count");
                var dimensions = new HashSet<ResourceLocation>();
                for (int i = 0; i < count; i++) dimensions.add(buffer.readResourceLocation());
                return new TopologyPayload(new Topology.Settings(bounds, dimensions));
            });

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
