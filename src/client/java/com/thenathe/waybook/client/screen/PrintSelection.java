package com.thenathe.waybook.client.screen;

import com.thenathe.waybook.client.map.MapCanvas;
import com.thenathe.waybook.item.MapPrinter;
import com.thenathe.waybook.survey.TileKey;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** The maps that are picked for printing: a rectangle on the grid of one scale. */
final class PrintSelection {
    private static final int GRID = 0x60402810;
    private static final int PICKED = 0x5040A0FF;
    private static final int PICKED_EDGE = 0xFF2060C0;
    /** Below this many pixels per map, a grid would hide what is under it. */
    private static final int SMALLEST_CELL = 6;

    private int scale;
    private boolean isEmpty = true;
    private int startX;
    private int startZ;
    private int endX;
    private int endZ;

    int scale() {
        return scale;
    }

    void setScale(int newScale) {
        scale = newScale;
        isEmpty = true;
    }

    void clear() {
        isEmpty = true;
    }

    void start(double blockX, double blockZ) {
        startX = TileKey.tile((int) Math.floor(blockX), scale);
        startZ = TileKey.tile((int) Math.floor(blockZ), scale);
        endX = startX;
        endZ = startZ;
        isEmpty = false;
    }

    void stretchTo(double blockX, double blockZ) {
        int most = MapPrinter.MOST_TILES - 1;
        endX = Math.clamp(TileKey.tile((int) Math.floor(blockX), scale), startX - most, startX + most);
        endZ = Math.clamp(TileKey.tile((int) Math.floor(blockZ), scale), startZ - most, startZ + most);
    }

    int columns() {
        return isEmpty ? 0 : Math.abs(endX - startX) + 1;
    }

    int rows() {
        return isEmpty ? 0 : Math.abs(endZ - startZ) + 1;
    }

    int count() {
        return columns() * rows();
    }

    TileKey first(MapPlace place) {
        return new TileKey(place.dimension(), place.layer(), scale, Math.min(startX, endX), Math.min(startZ, endZ));
    }

    void draw(GuiGraphicsExtractor graphics, MapCanvas canvas, double blocksPerPixel) {
        graphics.enableScissor(canvas.left, canvas.top, canvas.left + canvas.width, canvas.top + canvas.height);
        if (TileKey.blocks(scale) / blocksPerPixel >= SMALLEST_CELL) {
            int right = canvas.left + canvas.width;
            int bottom = canvas.top + canvas.height;
            int lastX = TileKey.tile((int) canvas.blockX(right, bottom), scale) + 1;
            int lastZ = TileKey.tile((int) canvas.blockZ(right, bottom), scale) + 1;
            for (int x = TileKey.tile((int) canvas.blockX(canvas.left, canvas.top), scale); x <= lastX; x++) {
                int line = (int) Math.round(canvas.screenX(TileKey.origin(x, scale), 0));
                graphics.fill(line, canvas.top, line + 1, bottom, GRID);
            }
            for (int z = TileKey.tile((int) canvas.blockZ(canvas.left, canvas.top), scale); z <= lastZ; z++) {
                int line = (int) Math.round(canvas.screenY(0, TileKey.origin(z, scale)));
                graphics.fill(canvas.left, line, right, line + 1, GRID);
            }
        }
        if (!isEmpty) {
            int left = (int) Math.round(canvas.screenX(TileKey.origin(Math.min(startX, endX), scale), 0));
            int right = (int) Math.round(canvas.screenX(TileKey.origin(Math.max(startX, endX) + 1, scale), 0));
            int top = (int) Math.round(canvas.screenY(0, TileKey.origin(Math.min(startZ, endZ), scale)));
            int bottom = (int) Math.round(canvas.screenY(0, TileKey.origin(Math.max(startZ, endZ) + 1, scale)));
            graphics.fill(left, top, right, bottom, PICKED);
            graphics.outline(left, top, right - left + 1, bottom - top + 1, PICKED_EDGE);
        }
        graphics.disableScissor();
    }
}
