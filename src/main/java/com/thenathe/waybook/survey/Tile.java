package com.thenathe.waybook.survey;

import org.jspecify.annotations.Nullable;

/**
 * The pixels of a tile, as vanilla's packed map colors with 0 for unexplored. Every row remembers when it last changed, so
 * that players who watch the tile are only sent what is new.
 */
public final class Tile {
    public static final int AREA = TileKey.SIZE * TileKey.SIZE;
    /** How many chunks a tile of the finest scale covers. */
    static final int CHUNKS = 64;
    /** For comparing two versions of a tile, it is cut into strips of this many rows. */
    public static final int STRIP_ROWS = 8;
    public static final int STRIPS = TileKey.SIZE / STRIP_ROWS;
    private static final int COLORS_PER_ENTRY = 4;

    private final byte[] colors;
    private final int[] rowRevisions = new int[TileKey.SIZE];
    private int revision;
    /** When each chunk was last seen, in seconds of the world's time. Only tiles of the finest scale have this. */
    private int @Nullable [] seen;

    Tile(byte[] colors, int revision) {
        this.colors = colors;
        this.revision = revision;
        for (int row = 0; row < rowRevisions.length; row++) {
            if (!isRowBlank(row)) {
                rowRevisions[row] = revision;
            }
        }
    }

    public static Tile blank() {
        return new Tile(new byte[AREA], 0);
    }

    /** The first four packed colors are all of "nothing". */
    public static boolean isBlank(byte color) {
        return (color & 0xFF) < COLORS_PER_ENTRY;
    }

    private boolean isRowBlank(int row) {
        for (int x = 0; x < TileKey.SIZE; x++) {
            if (!isBlank(get(x, row))) {
                return false;
            }
        }
        return true;
    }

    public byte get(int x, int z) {
        return colors[x + z * TileKey.SIZE];
    }

    int @Nullable [] seenTimes() {
        return seen;
    }

    /** 0 if that isn't known. */
    int seen(int chunk) {
        return seen == null ? 0 : seen[chunk];
    }

    void setSeen(int chunk, int time) {
        if (seen == null) {
            seen = new int[CHUNKS];
        }
        seen[chunk] = time;
    }

    /** One number for each strip, which almost certainly differs if the strip does. */
    public static int[] stripHashes(byte[] colors) {
        int[] hashes = new int[STRIPS];
        for (int index = 0; index < AREA; index++) {
            int strip = index / (TileKey.SIZE * STRIP_ROWS);
            hashes[strip] = 31 * hashes[strip] + colors[index];
        }
        return hashes;
    }

    boolean set(int x, int z, byte color, int newRevision) {
        int index = x + z * TileKey.SIZE;
        if (colors[index] == color) {
            return false;
        }
        colors[index] = color;
        rowRevisions[z] = newRevision;
        revision = newRevision;
        return true;
    }

    /** The color of the pixel that stands for four pixels here: the most common one, and of equally common ones the first. */
    byte average(int x, int z) {
        byte best = 0;
        int bestCount = 0;
        for (int candidate = 0; candidate < 4; candidate++) {
            byte color = get(x + (candidate & 1), z + (candidate >> 1));
            if (isBlank(color)) {
                continue;
            }
            int count = 0;
            for (int other = 0; other < 4; other++) {
                if (get(x + (other & 1), z + (other >> 1)) == color) {
                    count++;
                }
            }
            if (count > bestCount) {
                best = color;
                bestCount = count;
            }
        }
        return best;
    }

    public int revision() {
        return revision;
    }

    public boolean hasRowChangedSince(int row, int knownRevision) {
        return rowRevisions[row] > knownRevision;
    }

    public void copyRow(int row, byte[] target, int offset) {
        System.arraycopy(colors, row * TileKey.SIZE, target, offset, TileKey.SIZE);
    }

    public byte[] colors() {
        return colors;
    }
}
