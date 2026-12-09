package com.zinzinc.borderwarp.world;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.world.level.ChunkPos;

public final class ChunkImages {
    public static List<ChunkPos> around(WrapBounds bounds, ChunkPos center, int radius) {
        return around(bounds, center, radius, false);
    }

    public static List<ChunkPos> around(WrapBounds bounds, ChunkPos center, int radius, boolean includeCanonical) {
        var result = new ArrayList<ChunkPos>();
        // 遍历二维视野而非分开拼接四条边，四角不会遗漏或重复入队。
        for (int x = center.x - radius - 1; x <= center.x + radius + 1; x++) {
            for (int z = center.z - radius - 1; z <= center.z + radius + 1; z++) {
                if ((includeCanonical || !bounds.containsChunk(x, z))
                        && ChunkTrackingView.isWithinDistance(center.x, center.z, radius, x, z, true)) {
                    result.add(new ChunkPos(x, z));
                }
            }
        }
        return result;
    }

    private ChunkImages() {}
}
