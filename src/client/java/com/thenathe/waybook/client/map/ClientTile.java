package com.thenathe.waybook.client.map;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.thenathe.waybook.network.WaybookPayloads.TilePayload;
import com.thenathe.waybook.survey.Tile;
import com.thenathe.waybook.survey.TileKey;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.world.level.material.MapColor;
import org.jspecify.annotations.Nullable;

/** A tile as far as the server has sent it, or as it was kept from an earlier visit, with its picture. */
final class ClientTile implements AutoCloseable {
    private final byte[] colors;
    private int revision;
    private boolean changed = true;
    private @Nullable TextureResources picture;

    /** @param colors are changed in place when the server sends something */
    ClientTile(byte[] colors) {
        this.colors = colors;
    }

    /** 0 if the server hasn't said anything about this tile since the player joined. */
    int revision() {
        return revision;
    }

    boolean isBlank() {
        for (byte color : colors) {
            if (!Tile.isBlank(color)) {
                return false;
            }
        }
        return true;
    }

    List<Integer> stripHashes() {
        return Arrays.stream(Tile.stripHashes(colors)).boxed().toList();
    }

    void receive(TilePayload payload) {
        int offset = 0;
        for (int row = 0; row < TileKey.SIZE; row++) {
            if (payload.hasRow(row) && offset + TileKey.SIZE <= payload.colors().length) {
                System.arraycopy(payload.colors(), offset, colors, row * TileKey.SIZE, TileKey.SIZE);
                offset += TileKey.SIZE;
            }
        }
        revision = Math.max(1, payload.revision());
        changed |= offset > 0;
    }

    /** Draws the whole tile as a square of 128 units. */
    void draw(GuiGraphicsExtractor graphics) {
        if (changed) {
            updatePicture();
        }
        if (picture != null) {
            graphics.blit(picture.textureView(), picture.sampler(), 0, 0, TileKey.SIZE, TileKey.SIZE, 0, 1, 0, 1);
        }
    }

    private void updatePicture() {
        try (NativeImage image = new NativeImage(TileKey.SIZE, TileKey.SIZE, false)) {
            for (int z = 0; z < TileKey.SIZE; z++) {
                for (int x = 0; x < TileKey.SIZE; x++) {
                    image.setPixel(x, z, MapColor.getColorFromPackedId(colors[x + z * TileKey.SIZE]));
                }
            }
            if (picture == null) {
                picture = TextureResources.from2dImage(() -> "Waybook tile", image, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            } else {
                image.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), picture.texture());
            }
        }
        changed = false;
    }

    @Override
    public void close() {
        if (picture != null) {
            picture.close();
            picture = null;
        }
    }
}
