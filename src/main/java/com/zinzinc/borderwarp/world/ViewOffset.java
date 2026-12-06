package com.zinzinc.borderwarp.world;

/** A continuous client coordinate frame over canonical server coordinates. */
public record ViewOffset(int x, int z) {
    public static final ViewOffset ZERO = new ViewOffset(0, 0);
    public ViewOffset afterWrap(int dx, int dz) { return new ViewOffset(Math.subtractExact(x, dx), Math.subtractExact(z, dz)); }
    public double clientX(double serverX) { return serverX + x; }
    public double clientZ(double serverZ) { return serverZ + z; }
    public int chunkX(int serverX) { return serverX + (x >> 4); }
    public int chunkZ(int serverZ) { return serverZ + (z >> 4); }
}
