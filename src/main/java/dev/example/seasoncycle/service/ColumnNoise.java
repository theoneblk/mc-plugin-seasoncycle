package dev.example.seasoncycle.service;

/** Repeatable per-column randomness, so a place looks the same on every pass and after a restart. */
final class ColumnNoise {

    private static final int CELL = 6;

    private ColumnNoise() {
    }

    /** Independent value in [0, 1) for each column. */
    static double hash(int x, int z) {
        long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return ((h ^ (h >>> 31)) >>> 11) * 0x1.0p-53;
    }

    /** Value in [0, 1) that changes gradually between neighbouring columns, for drifts. */
    static double smooth(int x, int z) {
        int cellX = Math.floorDiv(x, CELL);
        int cellZ = Math.floorDiv(z, CELL);
        double fx = Math.floorMod(x, CELL) / (double) CELL;
        double fz = Math.floorMod(z, CELL) / (double) CELL;
        double near = hash(cellX, cellZ) * (1 - fx) + hash(cellX + 1, cellZ) * fx;
        double far = hash(cellX, cellZ + 1) * (1 - fx) + hash(cellX + 1, cellZ + 1) * fx;
        return near * (1 - fz) + far * fz;
    }
}
