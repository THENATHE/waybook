package com.thenathe.waybook.survey;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * One square of 128 by 128 pixels, exactly the area that a vanilla map of the same scale shows. Vanilla shifts its maps by
 * 64 blocks, and with that shift the tiles of one scale divide those of the next evenly.
 *
 * @param layer {@link Layers#SURFACE} or a band of heights
 * @param scale 0 for a block per pixel up to 4 for 16 blocks per pixel, as for vanilla maps
 */
public record TileKey(ResourceKey<Level> dimension, int layer, int scale, int x, int z) {
    public static final int SIZE = 128;
    public static final int COARSEST_SCALE = 4;
    private static final int VANILLA_SHIFT = 64;

    public static final StreamCodec<RegistryFriendlyByteBuf, TileKey> STREAM_CODEC = StreamCodec.composite(
            ResourceKey.streamCodec(Registries.DIMENSION), TileKey::dimension,
            ByteBufCodecs.VAR_INT, TileKey::layer,
            ByteBufCodecs.VAR_INT, TileKey::scale,
            ByteBufCodecs.VAR_INT, TileKey::x,
            ByteBufCodecs.VAR_INT, TileKey::z,
            TileKey::new);

    /** The pixel that a block falls in, counted from the grid's origin. */
    public static int pixel(int block, int scale) {
        return block + VANILLA_SHIFT >> scale;
    }

    /** The tile that a block falls in. */
    public static int tile(int block, int scale) {
        return Math.floorDiv(pixel(block, scale), SIZE);
    }

    /** The first block of a tile. */
    public static int origin(int tile, int scale) {
        return tile * blocks(scale) - VANILLA_SHIFT;
    }

    /** How many blocks a tile is wide. */
    public static int blocks(int scale) {
        return SIZE << scale;
    }

    public static TileKey at(ResourceKey<Level> dimension, int layer, int scale, int blockX, int blockZ) {
        return new TileKey(dimension, layer, scale, tile(blockX, scale), tile(blockZ, scale));
    }

    public int originX() {
        return origin(x, scale);
    }

    public int originZ() {
        return origin(z, scale);
    }

    public int centerX() {
        return originX() + blocks(scale) / 2;
    }

    public int centerZ() {
        return originZ() + blocks(scale) / 2;
    }

    /** The tile of the next coarser scale that covers this one. */
    public TileKey coarser() {
        return new TileKey(dimension, layer, scale + 1, x >> 1, z >> 1);
    }

    public boolean isValid() {
        return scale >= 0 && scale <= COARSEST_SCALE && layer >= Layers.SURFACE && layer < Layers.MOST_BANDS;
    }
}
