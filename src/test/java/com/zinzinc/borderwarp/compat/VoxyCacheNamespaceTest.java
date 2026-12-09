package com.zinzinc.borderwarp.compat;

import com.zinzinc.borderwarp.world.WrapBounds;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VoxyCacheNamespaceTest {
    @Test void ordinaryWorldKeepsItsCache() {
        assertEquals("world-hash", VoxyCacheNamespace.isolate("world-hash", null));
    }

    @Test void topologyAndCoordinateFormatSeparateStores() {
        var small = new WrapBounds(-128, 128, -128, 128);
        var defaults = new WrapBounds(-10000, 10000, -10000, 10000);
        String id = VoxyCacheNamespace.isolate("world-hash", small);
        assertNotEquals("world-hash", id);
        assertNotEquals(id, VoxyCacheNamespace.isolate("world-hash", defaults));
        assertNotEquals(id, VoxyCacheNamespace.isolate("other-world", small));
        assertNotEquals(id, VoxyCacheNamespace.isolate("world-hash", new WrapBounds(0, 256, -128, 128)));
        assertEquals(id, VoxyCacheNamespace.isolate("world-hash", new WrapBounds(-128, 128, -128, 128)));
        assertTrue(id.matches("[a-zA-Z0-9_-]+"));
    }
}
