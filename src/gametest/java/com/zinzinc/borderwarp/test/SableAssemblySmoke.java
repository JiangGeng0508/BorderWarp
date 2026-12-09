package com.zinzinc.borderwarp.test;

import com.zinzinc.borderwarp.BorderWarp;
import com.zinzinc.borderwarp.Topology;
import com.zinzinc.borderwarp.client.ClientView;
import com.zinzinc.borderwarp.network.WrapPayload;
import it.unimi.dsi.fastutil.shorts.ShortOpenHashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;

/** Real assembly, server tracking and client plot delivery in a disposable integrated world. */
public final class SableAssemblySmoke {
    private record Fixture(UUID id, BlockPos destination) {}
    private static CompletableFuture<Fixture> fixture;
    private static int ticks, readyTicks;
    private static boolean done;

    public static void tick(Minecraft client) {
        if (done || Topology.bounds(client.level) == null) return;
        try {
            if (fixture == null) {
                var server = client.getSingleplayerServer();
                var playerId = client.player.getUUID();
                fixture = server.submit(() -> {
                    try {
                        var player = server.getPlayerList().getPlayer(playerId);
                        var level = player.serverLevel();
                        player.teleportTo(level, 14.5, 161, 14.5, 135, 15);
                        for (int x = 3; x <= 18; x++) for (int z = 3; z <= 18; z++)
                            level.setBlock(new BlockPos(x, 158, z), Blocks.STONE.defaultBlockState(), 3);
                        var source = new BlockPos(8, 160, 8);
                        level.setBlock(source, Blocks.GOLD_BLOCK.defaultBlockState(), 3);
                        level.setBlock(source.east(), Blocks.CHEST.defaultBlockState(), 3);
                        var assembly = SableAssemblyTests.assemble(level, source, List.of(source, source.east()));
                        if (!level.getBlockState(assembly.destination()).is(Blocks.GOLD_BLOCK))
                            throw new AssertionError("Server lost the assembled gold block");
                        UUID id = (UUID) assembly.sublevel().getClass().getMethod("getUniqueId").invoke(assembly.sublevel());
                        return new Fixture(id, assembly.destination());
                    } catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
                });
            }
            if (++ticks > 600) throw new AssertionError("Client never received assembled Sable plot");
            if (!fixture.isDone()) return;
            var result = fixture.join();
            Object container = Class.forName("dev.ryanhcode.sable.api.sublevel.SubLevelContainer")
                    .getMethod("getContainer", Level.class).invoke(null, client.level);
            Object sublevel = container.getClass().getMethod("getSubLevel", UUID.class).invoke(container, result.id());
            if (sublevel == null || !client.level.getBlockState(result.destination()).is(Blocks.GOLD_BLOCK)) return;
            if (++readyTicks < 80) return;
            checkPackets(client, result.destination());
            Screenshot.grab(client.gameDirectory, "sable-assembly.png", client.getMainRenderTarget(), message -> {});
            BorderWarp.LOGGER.info("SABLE ASSEMBLY COMPLETE PASS: real server assembly, tracked client plot {}, block/chest delivery and updates in 3 view offsets", result.id());
            done = true;
            client.stop();
        } catch (Throwable error) {
            done = true;
            BorderWarp.LOGGER.error("SABLE ASSEMBLY FAIL", error);
            client.stop();
        }
    }

    private static void checkPackets(Minecraft client, BlockPos pos) {
        var chunk = (LevelChunk) client.level.getChunk(pos);
        if (!client.level.getBlockState(pos.east()).is(Blocks.CHEST) || client.level.getBlockEntity(pos.east()) == null)
            throw new AssertionError("Client lost assembled chest or block entity");
        var original = chunk.getBlockState(pos);
        for (int offset : new int[]{0, 256, -512}) {
            ClientView.prepare(new WrapPayload(offset, -offset));
            try {
                if (!ClientView.image(pos).equals(pos) || !ClientView.chunk(new ChunkPos(pos)).equals(new ChunkPos(pos)))
                    throw new AssertionError("View offset changed Sable storage coordinates");
                var alias = Topology.bounds(client.level);
                var terrainPos = new BlockPos(alias.blockX(pos.getX()), pos.getY(), alias.blockZ(pos.getZ()));
                var terrain = client.level.getBlockState(terrainPos);
                client.getConnection().handleBlockUpdate(new ClientboundBlockUpdatePacket(pos, Blocks.DIAMOND_BLOCK.defaultBlockState()));
                if (!client.level.getBlockState(pos).is(Blocks.DIAMOND_BLOCK))
                    throw new AssertionError("Single-block packet missed the Sable plot");
                chunk.setBlockState(pos, Blocks.EMERALD_BLOCK.defaultBlockState(), false);
                var section = chunk.getSection(chunk.getSectionIndex(pos.getY()));
                var updates = new ClientboundSectionBlocksUpdatePacket(SectionPos.of(pos),
                        new ShortOpenHashSet(new short[]{SectionPos.sectionRelativePos(pos)}), section);
                chunk.setBlockState(pos, original, false);
                updates.runUpdates((actual, state) -> {
                    if (!actual.equals(pos)) throw new AssertionError("Section packet changed plot coordinates");
                });
                client.getConnection().handleChunkBlocksUpdate(updates);
                if (!client.level.getBlockState(pos).is(Blocks.EMERALD_BLOCK) || !client.level.getBlockState(terrainPos).equals(terrain))
                    throw new AssertionError("Section update changed ordinary terrain or missed the plot");
            } finally {
                chunk.setBlockState(pos, original, false);
                ClientView.prepare(new WrapPayload(-offset, offset));
            }
        }
    }
}
