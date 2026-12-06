package com.zinzinc.borderwarp.world;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class ViewOffsetTest {
    @Test void wrapsKeepTheClientPositionAndChunkCoordinatesContinuous() {
        var offset = ViewOffset.ZERO.afterWrap(-4096, 8192);
        assertEquals(2048.25, offset.clientX(-2047.75));
        assertEquals(-4096.5, offset.clientZ(4095.5));
        assertEquals(128, offset.chunkX(-128));
        assertEquals(-257, offset.chunkZ(255));
    }

    @Test void repeatedRectangularCornerWrapsRemainExactAndReversible() {
        var bounds = new WrapBounds(-1024, 3072, -2048, 6144);
        var offset = ViewOffset.ZERO;
        for (int i = 0; i < 1000; i++) {
            offset = offset.afterWrap(-bounds.width(), bounds.depth());
            double x = 3072.25 + i * (double) bounds.width();
            double z = -2048.5 - i * (double) bounds.depth();
            assertEquals(x, offset.clientX(bounds.wrapX(x)));
            assertEquals(z, offset.clientZ(bounds.wrapZ(z)));
            assertEquals((int) Math.floor(x / 16), offset.chunkX((int) Math.floor(bounds.wrapX(x) / 16)));
            assertEquals(bounds.wrapX(x), bounds.wrapX(offset.clientX(bounds.wrapX(x))));
        }
        for (int i = 0; i < 1000; i++) offset = offset.afterWrap(bounds.width(), -bounds.depth());
        assertEquals(ViewOffset.ZERO, offset);
    }

    @Test void serverMovementUsesTheNearestCanonicalFrameRatherThanAWorldSizedJump() {
        var bounds = new WrapBounds(-128, 128, -128, 128);
        assertEquals(-127.5, bounds.nearestX(128.5, -127.75));
        assertEquals(128.1, bounds.nearestX(128.1 + 256 * 20, 127.9), 1e-9);
        assertEquals(-128.1, bounds.nearestZ(-128.1 - 256 * 20, -127.9), 1e-9);
    }
}
