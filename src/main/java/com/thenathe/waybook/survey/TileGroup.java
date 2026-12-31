package com.thenathe.waybook.survey;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/** Sixteen neighboring tiles that share a file. */
public final class TileGroup {
    static final int WIDTH_BITS = 2;
    static final int WIDTH = 1 << WIDTH_BITS;
    private static final int MAGIC = 0x57425447;
    /** Since 2, tiles of the finest scale say when each of their chunks was seen. */
    private static final int FORMAT = 2;

    private final @Nullable Tile[] tiles = new Tile[WIDTH * WIDTH];
    public boolean dirty;
    public long lastUsed;

    private static int index(int tileX, int tileZ) {
        return (tileX & WIDTH - 1) + (tileZ & WIDTH - 1) * WIDTH;
    }

    /** The group that a tile is in, with the position of the group in place of that of the tile. */
    public static TileKey keyOf(TileKey tile) {
        return new TileKey(tile.dimension(), tile.layer(), tile.scale(), tile.x() >> WIDTH_BITS, tile.z() >> WIDTH_BITS);
    }

    public static Path fileIn(Path folder, TileKey group) {
        Identifier dimension = group.dimension().identifier();
        String layer = group.layer() == Layers.SURFACE ? "surface" : "band" + group.layer();
        return folder.resolve(dimension.getNamespace()).resolve(dimension.getPath()).resolve(layer).resolve("scale" + group.scale())
                .resolve(group.x() + "." + group.z() + ".tiles");
    }

    public @Nullable Tile get(int tileX, int tileZ) {
        return tiles[index(tileX, tileZ)];
    }

    public Tile getOrCreate(int tileX, int tileZ) {
        int index = index(tileX, tileZ);
        if (tiles[index] == null) {
            tiles[index] = new Tile(new byte[Tile.AREA], 0);
        }
        return tiles[index];
    }

    public byte[] write() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(tiles.length * Tile.AREA + 64);
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeInt(MAGIC);
            out.writeByte(FORMAT);
            int present = 0;
            for (int index = 0; index < tiles.length; index++) {
                present |= tiles[index] != null ? 1 << index : 0;
            }
            out.writeShort(present);
            for (Tile tile : tiles) {
                if (tile != null) {
                    out.write(tile.colors());
                    int[] seen = tile.seenTimes();
                    out.writeBoolean(seen != null);
                    for (int chunk = 0; seen != null && chunk < seen.length; chunk++) {
                        out.writeInt(seen[chunk]);
                    }
                }
            }
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
        return bytes.toByteArray();
    }

    public static TileGroup read(byte[] content, int revision) throws IOException {
        TileGroup group = new TileGroup();
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(content))) {
            if (in.readInt() != MAGIC) {
                throw new IOException("not a Waybook map file");
            }
            int format = in.readUnsignedByte();
            if (format > FORMAT) {
                throw new IOException("format " + format + " is from a newer Waybook");
            }
            int present = in.readUnsignedShort();
            for (int index = 0; index < group.tiles.length; index++) {
                if ((present & 1 << index) != 0) {
                    byte[] colors = new byte[Tile.AREA];
                    in.readFully(colors);
                    Tile tile = new Tile(colors, revision);
                    if (format >= 2 && in.readBoolean()) {
                        for (int chunk = 0; chunk < Tile.CHUNKS; chunk++) {
                            tile.setSeen(chunk, in.readInt());
                        }
                    }
                    group.tiles[index] = tile;
                }
            }
        }
        return group;
    }
}
