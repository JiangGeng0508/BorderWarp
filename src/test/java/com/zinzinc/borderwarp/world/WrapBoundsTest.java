package com.zinzinc.borderwarp.world;

import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WrapBoundsTest {
    private final WrapBounds bounds = new WrapBounds(-2048, 2048, -1024, 3072);

    @Test void defaultHalfSizeUsesNonPowerOfTwoPeriod() {
        var defaults = new WrapBounds(-10000, 10000, -10000, 10000);
        assertEquals(-10000, defaults.wrapX(10000));
        assertEquals(9999.75, defaults.wrapX(-10000.25));
        assertEquals(-9999.5, defaults.wrapX(10000.5 + 20000 * 400.0));
        assertEquals(-625, defaults.chunkX(625));
        assertEquals(624, defaults.chunkX(-626));
        var random = new Random(10000);
        for (int i = 0; i < 20000; i++) {
            int x = random.nextInt();
            assertEquals(defaults.blockX(x) >> 4, defaults.chunkX(x >> 4));
            assertEquals(x & 15, defaults.blockX(x) & 15);
        }
    }

    @Test void halfOpenEdgesAndFractions() {
        assertEquals(-2048, bounds.wrapX(2048));
        assertEquals(2047.75, bounds.wrapX(-2048.25));
        assertEquals(-2047.875, bounds.wrapX(2048.125));
        assertEquals(-1024, bounds.wrapZ(3072));
        assertTrue(bounds.contains(-2048, -1024));
        assertFalse(bounds.contains(2048, 0));
        assertFalse(bounds.contains(0, 3072));
    }

    @Test void rectangularOffsetWorld() {
        var offset = new WrapBounds(1024, 1536, -4096, -3072);
        assertEquals(1024.25, offset.wrapX(1536.25));
        assertEquals(-3072.25, offset.wrapZ(-4096.25));
        assertEquals(64, offset.chunkX(96));
        assertEquals(-193, offset.chunkZ(-257));
    }

    @Test void arbitraryOvershootAndCorners() {
        assertEquals(-2047.5, bounds.wrapX(2048 + 4096 * 1000.0 + 0.5));
        assertEquals(3071.5, bounds.wrapZ(-1024 - 4096 * 1000.0 - 0.5));
        assertEquals(0, bounds.blockX(Integer.MIN_VALUE));
        assertEquals(-1, bounds.blockX(Integer.MAX_VALUE));
    }

    @Test void oppositeFacesHaveShortDistance() {
        assertEquals(0.5, bounds.deltaX(-2047.75 - 2047.75));
        assertEquals(-0.5, bounds.deltaX(2047.75 - -2047.75));
        assertEquals(2048.25, bounds.nearestX(-2047.75, 2047.75));
        assertEquals(3072.25, bounds.nearestZ(-1023.75, 3071.75));
    }

    @Test void blockAndChunkMappingAgreeForRandomCoordinates() {
        var random = new Random(0xB0ADEAL);
        for (int i = 0; i < 20_000; i++) {
            int x = random.nextInt(), z = random.nextInt();
            assertEquals(bounds.blockX(x) >> 4, bounds.chunkX(x >> 4));
            assertEquals(bounds.blockZ(z) >> 4, bounds.chunkZ(z >> 4));
            assertEquals(x & 15, bounds.blockX(x) & 15);
            assertEquals(z & 15, bounds.blockZ(z) & 15);
            assertTrue(bounds.contains(bounds.blockX(x), bounds.blockZ(z)));
        }
    }

    @Test void periodicAndIdempotentForRandomFractions() {
        var random = new Random(42);
        for (int i = 0; i < 20_000; i++) {
            double x = random.nextDouble(-30_000_000, 30_000_000);
            double wrapped = bounds.wrapX(x);
            assertTrue(wrapped >= bounds.minX() && wrapped < bounds.maxX());
            assertEquals(wrapped, bounds.wrapX(wrapped));
            assertEquals(wrapped, bounds.wrapX(x + 4096), 1.0e-8);
            assertEquals(x, bounds.nearestX(wrapped, x), 1.0e-8);
        }
    }

    @Test void invalidBoundsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new WrapBounds(-2047, 2048, -1024, 1024));
        assertThrows(IllegalArgumentException.class, () -> new WrapBounds(2048, -2048, -1024, 1024));
        assertThrows(IllegalArgumentException.class, () -> new WrapBounds(0, 128, 0, 256));
        assertThrows(IllegalArgumentException.class, () -> bounds.wrapX(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> bounds.wrapZ(Double.POSITIVE_INFINITY));
    }
}
