package com.thenathe.waybook;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.annotations.SerializedName;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** The server's settings, in {@code config/waybook.json}. In single-player the settings screen changes them. */
public final class WaybookConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static final int SMALLEST_RADIUS = 2;
    public static final int LARGEST_RADIUS = 16;
    public static final int MOST_CHUNKS_PER_TICK = 8;
    private static WaybookConfig current;

    @SerializedName("view_radius")
    private int viewRadius = 8;
    @SerializedName("chunks_per_tick")
    private int chunksPerTick = 2;
    /** Also maps caves under the surface, in worlds without a ceiling. */
    @SerializedName("map_caves")
    public boolean mapCaves = false;
    @SerializedName("prints_cost_maps")
    public boolean printsCostMaps = true;
    @SerializedName("mark_deaths")
    public boolean markDeaths = true;
    /** Players whose atlases have a quill with the same name see each other on them. */
    @SerializedName("show_other_holders")
    public boolean showOtherHolders = true;

    /** Whether players keep their atlases, with everything in them, when they die. */
    @SerializedName("keep_atlas_on_death")
    public boolean keepAtlasOnDeath = false;

    public static WaybookConfig get() {
        if (current == null) {
            current = load();
        }
        return current;
    }

    /** How far from the player chunks are mapped, in chunks. */
    public int viewRadius() {
        return Math.clamp(viewRadius, SMALLEST_RADIUS, LARGEST_RADIUS);
    }

    public void setViewRadius(int radius) {
        viewRadius = radius;
    }

    public int chunksPerTick() {
        return Math.clamp(chunksPerTick, 1, MOST_CHUNKS_PER_TICK);
    }

    public void setChunksPerTick(int chunks) {
        chunksPerTick = chunks;
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("waybook.json");
    }

    private static WaybookConfig load() {
        WaybookConfig config = new WaybookConfig();
        if (Files.isRegularFile(file())) {
            try {
                WaybookConfig read = GSON.fromJson(Files.readString(file()), WaybookConfig.class);
                return read != null ? read : config;
            } catch (IOException | JsonParseException failure) {
                Waybook.LOGGER.warn("Couldn't read {}; using the defaults", file(), failure);
                return config;
            }
        }
        config.save();
        return config;
    }

    public void save() {
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(this) + "\n");
        } catch (IOException failure) {
            Waybook.LOGGER.warn("Couldn't save {}", file(), failure);
        }
    }
}
