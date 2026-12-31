package com.thenathe.waybook.client.screen;

import com.thenathe.waybook.survey.Layers;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.dimension.DimensionType;

/** A world and a layer of it that the atlas screen can show. */
record MapPlace(ResourceKey<Level> dimension, int layer) {
    private static final int SEA_LEVEL = 63;

    static MapPlace of(LocalPlayer player) {
        return new MapPlace(player.level().dimension(), Layers.at(player.level(), player.getBlockY()));
    }

    /** All worlds of the server, with the vanilla ones first. */
    static List<ResourceKey<Level>> dimensions() {
        List<ResourceKey<Level>> vanilla = List.of(Level.OVERWORLD, Level.NETHER, Level.END);
        List<ResourceKey<Level>> all = new ArrayList<>(Minecraft.getInstance().getConnection().levels());
        all.sort(Comparator.<ResourceKey<Level>>comparingInt(key -> vanilla.contains(key) ? vanilla.indexOf(key) : vanilla.size())
                .thenComparing(key -> key.identifier().toString()));
        return all;
    }

    static Component nameOf(ResourceKey<Level> dimension) {
        String name = Arrays.stream(dimension.identifier().getPath().split("[_/]+"))
                .filter(word -> !word.isEmpty())
                .map(word -> Character.toUpperCase(word.charAt(0)) + word.substring(1))
                .collect(Collectors.joining(" "));
        return Component.translatableWithFallback(dimension.identifier().toLanguageKey("dimension"), name);
    }

    Component layerName() {
        if (layer == Layers.SURFACE) {
            return Component.translatable("waybook.layer.surface");
        }
        int bottom = Layers.bottom(heights(), layer);
        return Component.translatable("waybook.layer.band", bottom, bottom + Layers.BAND_HEIGHT - 1);
    }

    MapPlace in(ResourceKey<Level> otherDimension) {
        MapPlace other = new MapPlace(otherDimension, Layers.SURFACE);
        return other.hasCeiling() ? new MapPlace(otherDimension, 2) : other;
    }

    boolean canGo(int steps) {
        return !go(steps).equals(this);
    }

    /** One layer up or down. Where there is a sky the surface comes above all the caves. */
    MapPlace go(int step) {
        int highest = Layers.bands(heights()) - 1;
        if (layer == Layers.SURFACE) {
            return step < 0 ? new MapPlace(dimension, firstCaveLayer()) : this;
        }
        if (layer + step > highest && !hasCeiling()) {
            return new MapPlace(dimension, Layers.SURFACE);
        }
        return new MapPlace(dimension, Math.clamp(layer + step, 0, highest));
    }

    /** The caves at the height of the player, or those at sea level if that is another world. */
    private int firstCaveLayer() {
        Minecraft minecraft = Minecraft.getInstance();
        boolean here = minecraft.level.dimension() == dimension;
        return Layers.band(heights(), here ? minecraft.player.getBlockY() : SEA_LEVEL - 1);
    }

    private boolean hasCeiling() {
        Level current = Minecraft.getInstance().level;
        if (current.dimension() == dimension) {
            return current.dimensionType().hasCeiling();
        }
        DimensionType type = type();
        return type != null && type.hasCeiling();
    }

    private LevelHeightAccessor heights() {
        Level current = Minecraft.getInstance().level;
        DimensionType type = type();
        return current.dimension() == dimension || type == null ? current : LevelHeightAccessor.create(type.minY(), type.height());
    }

    /** The client isn't told the types of worlds it isn't in, but in practice they go by the same name. */
    private DimensionType type() {
        return Minecraft.getInstance().level.registryAccess().lookupOrThrow(Registries.DIMENSION_TYPE).getValue(dimension.identifier());
    }
}
