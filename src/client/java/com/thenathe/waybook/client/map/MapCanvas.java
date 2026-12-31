package com.thenathe.waybook.client.map;

import com.thenathe.waybook.network.WaybookPayloads;
import com.thenathe.waybook.survey.TileKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** A rectangle of the screen with a piece of the map in it, and where on the screen each place of the world is. */
public final class MapCanvas {
    private static final int UNEXPLORED = 0xFFD3BD93;

    public final int left;
    public final int top;
    public final int width;
    public final int height;
    private final ResourceKey<Level> dimension;
    private final int layer;
    private final double centerX;
    private final double centerZ;
    private final double blocksPerPixel;
    private final double sine;
    private final double cosine;

    /** @param rotation clockwise, in radians */
    public MapCanvas(int left, int top, int width, int height, ResourceKey<Level> dimension, int layer,
            double centerX, double centerZ, double blocksPerPixel, double rotation) {
        this.left = left;
        this.top = top;
        this.width = width;
        this.height = height;
        this.dimension = dimension;
        this.layer = layer;
        this.centerX = centerX;
        this.centerZ = centerZ;
        this.blocksPerPixel = blocksPerPixel;
        this.sine = Math.sin(rotation);
        this.cosine = Math.cos(rotation);
    }

    /** How far one can zoom out before there are more tiles than the client may ask for. At the edges, two more can show than fit. */
    public static double farthestZoom(int width, int height) {
        double across = (double) width / TileKey.blocks(TileKey.COARSEST_SCALE);
        double down = (double) height / TileKey.blocks(TileKey.COARSEST_SCALE);
        double edges = across + down;
        // Solves (across * zoom + 2) * (down * zoom + 2) = MOST_WATCHED.
        return (Math.sqrt(edges * edges + across * down * (WaybookPayloads.MOST_WATCHED - 4)) - edges) / (across * down);
    }

    public double screenX(double x, double z) {
        return left + width / 2.0 + ((x - centerX) * cosine - (z - centerZ) * sine) / blocksPerPixel;
    }

    public double screenY(double x, double z) {
        return top + height / 2.0 + ((x - centerX) * sine + (z - centerZ) * cosine) / blocksPerPixel;
    }

    public double blockX(double screenX, double screenY) {
        double dx = (screenX - left - width / 2.0) * blocksPerPixel;
        double dy = (screenY - top - height / 2.0) * blocksPerPixel;
        return centerX + dx * cosine + dy * sine;
    }

    public double blockZ(double screenX, double screenY) {
        double dx = (screenX - left - width / 2.0) * blocksPerPixel;
        double dy = (screenY - top - height / 2.0) * blocksPerPixel;
        return centerZ - dx * sine + dy * cosine;
    }

    /** The scale whose pixels come closest to those of the screen without being smaller. */
    private int finestScale() {
        double blocksPerScreenPixel = blocksPerPixel / Minecraft.getInstance().getWindow().getGuiScale();
        int scale = 0;
        while (scale < TileKey.COARSEST_SCALE && blocksPerScreenPixel > 1 << scale) {
            scale++;
        }
        return scale;
    }

    /**
     * Coarser tiles go below the finer ones, for places that only a map of a larger scale has shown so far. A very large window
     * does without the finest if there would be too many.
     */
    public void draw(GuiGraphicsExtractor graphics) {
        graphics.enableScissor(left, top, left + width, top + height);
        graphics.fill(left, top, left + width, top + height, UNEXPLORED);
        double reachX = (Math.abs(cosine) * width + Math.abs(sine) * height) / 2 * blocksPerPixel;
        double reachZ = (Math.abs(sine) * width + Math.abs(cosine) * height) / 2 * blocksPerPixel;
        int tiles = 0;
        for (int scale = TileKey.COARSEST_SCALE; scale >= finestScale(); scale--) {
            int firstX = TileKey.tile((int) Math.floor(centerX - reachX), scale);
            int firstZ = TileKey.tile((int) Math.floor(centerZ - reachZ), scale);
            int lastX = TileKey.tile((int) Math.ceil(centerX + reachX), scale);
            int lastZ = TileKey.tile((int) Math.ceil(centerZ + reachZ), scale);
            tiles += (lastX - firstX + 1) * (lastZ - firstZ + 1);
            if (tiles > WaybookPayloads.MOST_WATCHED) {
                break;
            }
            for (int z = firstZ; z <= lastZ; z++) {
                for (int x = firstX; x <= lastX; x++) {
                    drawTile(graphics, new TileKey(dimension, layer, scale, x, z));
                }
            }
        }
        graphics.disableScissor();
    }

    private void drawTile(GuiGraphicsExtractor graphics, TileKey key) {
        ClientTile tile = AtlasView.tile(key);
        if (tile == null) {
            return;
        }
        float size = (float) ((1 << key.scale()) / blocksPerPixel);
        graphics.pose().pushMatrix();
        graphics.pose().translate((float) screenX(key.originX(), key.originZ()), (float) screenY(key.originX(), key.originZ()));
        graphics.pose().rotate((float) Math.atan2(sine, cosine));
        graphics.pose().scale(size, size);
        tile.draw(graphics);
        graphics.pose().popMatrix();
    }
}
