package com.thenathe.waybook.survey;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import org.jspecify.annotations.Nullable;

/** Works out what a chunk looks like on a map, in the colors and with the shading of vanilla's maps. */
public final class Sampler {
    private static final int WIDTH = 16;
    /** How far below a band the ground is still shown if the band itself is empty there, as over a lava sea. */
    private static final int LOOK_BELOW = 48;
    private static final int NO_HEIGHT = Integer.MIN_VALUE;

    private final ServerLevel level;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    /** What the last column that was looked at came to. */
    private MapColor color = MapColor.NONE;
    private int height;
    private int waterDepth;

    private Sampler(ServerLevel level) {
        this.level = level;
    }

    /** The packed colors of the chunk's 256 columns, or null if it isn't loaded. Never loads a chunk. */
    public static byte @Nullable [] sample(ServerLevel level, int layer, int chunkX, int chunkZ) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
        if (chunk == null || chunk.isEmpty()) {
            return null;
        }
        return new Sampler(level).sample(chunk, level.getChunkSource().getChunkNow(chunkX, chunkZ - 1), layer);
    }

    private byte[] sample(LevelChunk chunk, @Nullable LevelChunk north, int layer) {
        byte[] colors = new byte[WIDTH * WIDTH];
        int left = chunk.getPos().getMinBlockX();
        int top = chunk.getPos().getMinBlockZ();
        for (int x = 0; x < WIDTH; x++) {
            int northHeight = NO_HEIGHT;
            if (north != null) {
                look(north, layer, left + x, top - 1);
                northHeight = height;
            }
            for (int z = 0; z < WIDTH; z++) {
                look(chunk, layer, left + x, top + z);
                colors[x + z * WIDTH] = color.getPackedId(brightness(northHeight, left + x + top + z));
                northHeight = height;
            }
        }
        return colors;
    }

    private void look(LevelChunk chunk, int layer, int x, int z) {
        waterDepth = 0;
        if (layer == Layers.SURFACE) {
            findGround(chunk, x, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), z, level.getMinY());
        } else {
            lookInBand(chunk, layer, x, z);
        }
    }

    /**
     * In a cave the ground is below the first gap from the top of the band. Without a gap it is all rock, unless there is
     * water or lava in it.
     */
    private void lookInBand(LevelChunk chunk, int layer, int x, int z) {
        int bottom = Layers.bottom(level, layer);
        int y = Math.min(bottom + Layers.BAND_HEIGHT, level.getMaxY() + 1) - 1;
        int liquid = NO_HEIGHT;
        BlockState state = chunk.getBlockState(pos.set(x, y, z));
        while (y >= bottom && !isOpen(state)) {
            if (liquid == NO_HEIGHT && !state.getFluidState().isEmpty()) {
                liquid = y;
            }
            state = chunk.getBlockState(pos.set(x, --y, z));
        }
        if (y < bottom && liquid != NO_HEIGHT) {
            y = liquid;
        }
        if (y < bottom) {
            color = MapColor.COLOR_BLACK;
            height = NO_HEIGHT;
            return;
        }
        findGround(chunk, x, y, z, Math.max(level.getMinY(), bottom - LOOK_BELOW));
    }

    private boolean isOpen(BlockState state) {
        return state.getMapColor(level, pos) == MapColor.NONE;
    }

    private void findGround(LevelChunk chunk, int x, int fromY, int z, int lowestY) {
        int y = fromY;
        BlockState state = chunk.getBlockState(pos.set(x, y, z));
        while (isOpen(state) && y > lowestY) {
            state = chunk.getBlockState(pos.set(x, --y, z));
        }
        height = y;
        if (!state.getFluidState().isEmpty()) {
            if (!state.isFaceSturdy(level, pos, Direction.UP)) {
                state = state.getFluidState().createLegacyBlock();
            }
            color = state.getMapColor(level, pos);
            waterDepth = color == MapColor.WATER ? depth(chunk, x, y, z) : 0;
        } else {
            color = state.getMapColor(level, pos);
        }
        if (color == MapColor.NONE) {
            color = MapColor.COLOR_BLACK;
        }
    }

    private int depth(LevelChunk chunk, int x, int surfaceY, int z) {
        int y = surfaceY;
        while (y > level.getMinY() && !chunk.getBlockState(pos.set(x, y, z)).getFluidState().isEmpty()) {
            y--;
        }
        return surfaceY - y;
    }

    /** Slopes facing north are dark and those facing south light; water gets darker with depth, in a checkered transition. */
    private MapColor.Brightness brightness(int northHeight, int checker) {
        boolean odd = (checker & 1) != 0;
        if (color == MapColor.WATER) {
            double darkness = waterDepth * 0.1 + (odd ? 0.2 : 0.0);
            if (darkness < 0.5) {
                return MapColor.Brightness.HIGH;
            }
            return darkness > 0.9 ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
        }
        if (height == NO_HEIGHT) {
            return MapColor.Brightness.LOWEST;
        }
        if (northHeight == NO_HEIGHT || height == northHeight) {
            return MapColor.Brightness.NORMAL;
        }
        return height > northHeight ? MapColor.Brightness.HIGH : MapColor.Brightness.LOW;
    }
}
