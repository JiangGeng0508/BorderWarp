package com.zinzinc.borderwarp.world;

/** Pure topology arithmetic. Both axes use half-open block intervals; Y is never transformed. */
public record WrapBounds(int minX, int maxX, int minZ, int maxZ) {
    public WrapBounds {
        if ((minX & 15) != 0 || (maxX & 15) != 0 || (minZ & 15) != 0 || (maxZ & 15) != 0) {
            throw new IllegalArgumentException("BorderWarp boundaries must align to 16-block chunks");
        }
        if ((long) maxX - minX < 256 || (long) maxZ - minZ < 256
                || minX < -29_000_000 || maxX > 29_000_000 || minZ < -29_000_000 || maxZ > 29_000_000) {
            throw new IllegalArgumentException("BorderWarp needs min < max, at least 256 blocks per axis, within +/-29000000");
        }
    }

    public int width() { return maxX - minX; }
    public int depth() { return maxZ - minZ; }
    public double wrapX(double x) { return wrap(x, minX, width()); }
    public double wrapZ(double z) { return wrap(z, minZ, depth()); }
    public int blockX(int x) { return minX + (int) Math.floorMod((long) x - minX, width()); }
    public int blockZ(int z) { return minZ + (int) Math.floorMod((long) z - minZ, depth()); }
    public int chunkX(int x) { return (minX >> 4) + (int) Math.floorMod((long) x - (minX >> 4), width() >> 4); }
    public int chunkZ(int z) { return (minZ >> 4) + (int) Math.floorMod((long) z - (minZ >> 4), depth() >> 4); }
    public boolean contains(double x, double z) { return x >= minX && x < maxX && z >= minZ && z < maxZ; }
    public boolean containsChunk(int x, int z) { return x >= (minX >> 4) && x < (maxX >> 4) && z >= (minZ >> 4) && z < (maxZ >> 4); }
    public double deltaX(double delta) { return shortest(delta, width()); }
    public double deltaZ(double delta) { return shortest(delta, depth()); }
    public double nearestX(double x, double reference) { return reference + deltaX(x - reference); }
    public double nearestZ(double z, double reference) { return reference + deltaZ(z - reference); }

    private static double wrap(double value, int min, int size) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException("Non-finite world coordinate");
        if (value >= min && value < (double) min + size) return value;
        double result = value - Math.floor((value - min) / size) * size;
        return result >= (double) min + size ? min : result < min ? min : result;
    }

    private static double shortest(double delta, int period) {
        return delta - Math.floor(delta / period + 0.5) * period;
    }
}
