package com.thenathe.waybook.survey;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.junit.jupiter.api.Test;

class TileKeyTest {
    /** A tile has to be exactly the area of the vanilla map there, or stored and printed maps would be off. */
    @Test
    void tilesLieWhereVanillasMapsDo() {
        for (int scale = 0; scale <= TileKey.COARSEST_SCALE; scale++) {
            for (int block = -5000; block <= 5000; block += 37) {
                MapItemSavedData map = MapItemSavedData.createFresh(block, -block, (byte) scale, true, false, Level.OVERWORLD);
                TileKey tile = TileKey.at(Level.OVERWORLD, Layers.SURFACE, scale, block, -block);
                assertEquals(map.centerX, tile.centerX());
                assertEquals(map.centerZ, tile.centerZ());
            }
        }
    }

    @Test
    void coarserTilesCoverTheFinerOnes() {
        for (int block = -9000; block <= 9000; block += 61) {
            TileKey tile = TileKey.at(Level.OVERWORLD, Layers.SURFACE, 0, block, block);
            for (int scale = 1; scale <= TileKey.COARSEST_SCALE; scale++) {
                tile = tile.coarser();
                assertEquals(TileKey.at(Level.OVERWORLD, Layers.SURFACE, scale, block, block), tile);
            }
        }
    }
}
