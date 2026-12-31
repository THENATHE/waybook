package com.thenathe.waybook.survey;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;

/**
 * The surface as seen from the sky, or, where there is a ceiling, a map for each band of heights. A band is numbered from
 * the bottom of the world.
 */
public final class Layers {
    public static final int SURFACE = -1;
    public static final int BAND_HEIGHT = 32;
    public static final int MOST_BANDS = 256;

    private Layers() {
    }

    public static int band(LevelHeightAccessor level, int y) {
        return Math.clamp(Math.floorDiv(y - level.getMinY(), BAND_HEIGHT), 0, bands(level) - 1);
    }

    public static int bands(LevelHeightAccessor level) {
        return Math.ceilDiv(level.getHeight(), BAND_HEIGHT);
    }

    public static int bottom(LevelHeightAccessor level, int band) {
        return level.getMinY() + band * BAND_HEIGHT;
    }

    /** The layer that someone at this height is on. */
    public static int at(Level level, int y) {
        return level.dimensionType().hasCeiling() ? band(level, y) : SURFACE;
    }
}
