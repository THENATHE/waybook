package com.thenathe.waybook.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import org.junit.jupiter.api.Test;

class ExplorerTest {
    @Test
    void timesOfChunksFarBehindAreForgotten() {
        Long2LongOpenHashMap times = new Long2LongOpenHashMap();
        int[][] near = {{-1875000, 1874999}, {-1875003, 1875002}, {-1874997, 1874996}};
        int[][] far = {{-1875004, 1874999}, {-1875000, 1875003}, {0, 0}, {1875000, -1874999}, {-1874000, 1874999}};
        for (int layer : new int[] {-1, 0, 7}) {
            for (int[] chunk : near) {
                times.put(Explorer.timeKey(layer, chunk[0], chunk[1]), 1);
            }
            for (int[] chunk : far) {
                times.put(Explorer.timeKey(layer, chunk[0], chunk[1]), 1);
            }
        }
        Explorer.forgetFarChunks(times, -1875000, 1874999, 3);
        assertEquals(3 * near.length, times.size());
        for (int layer : new int[] {-1, 0, 7}) {
            for (int[] chunk : near) {
                assertTrue(times.containsKey(Explorer.timeKey(layer, chunk[0], chunk[1])));
            }
        }
    }
}
