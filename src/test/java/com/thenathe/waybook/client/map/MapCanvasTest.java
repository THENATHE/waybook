package com.thenathe.waybook.client.map;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.waybook.network.WaybookPayloads;
import com.thenathe.waybook.survey.TileKey;
import org.junit.jupiter.api.Test;

class MapCanvasTest {
    @Test
    void allTilesCanBeAskedForAtTheFarthestZoom() {
        int[][] windows = {{320, 220}, {960, 516}, {1920, 1056}, {3840, 2136}, {5120, 1416}};
        for (int[] window : windows) {
            double blocksPerPixel = MapCanvas.farthestZoom(window[0], window[1]);
            int tiles = mostTilesAlong(window[0] * blocksPerPixel) * mostTilesAlong(window[1] * blocksPerPixel);
            assertTrue(tiles <= WaybookPayloads.MOST_WATCHED, tiles + " tiles in " + window[0] + " by " + window[1]);
            assertTrue(tiles > WaybookPayloads.MOST_WATCHED * 0.8, "it could zoom out farther than " + blocksPerPixel);
        }
    }

    private static int mostTilesAlong(double blocks) {
        return (int) Math.floor(blocks / TileKey.blocks(TileKey.COARSEST_SCALE)) + 2;
    }
}
