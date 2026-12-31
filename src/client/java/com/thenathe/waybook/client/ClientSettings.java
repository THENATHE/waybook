package com.thenathe.waybook.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.annotations.SerializedName;
import com.thenathe.waybook.Waybook;
import com.thenathe.waybook.client.hud.MinimapCorner;
import com.thenathe.waybook.client.hud.MinimapWhen;
import com.thenathe.waybook.client.settings.Accent;
import com.thenathe.waybook.client.settings.LookPreferences;
import com.thenathe.waybook.client.settings.SettingsStyle;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.loader.api.FabricLoader;

/** This player's own choices, in {@code config/waybook-client.json}. */
public final class ClientSettings implements LookPreferences {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static final int SMALLEST_MINIMAP = 48;
    public static final int LARGEST_MINIMAP = 200;
    /** Blocks per pixel of the interface. */
    private static final double[] ZOOMS = {0.25, 0.5, 1, 2, 4, 8, 16};
    private static final int DEFAULT_ZOOM = 2;
    private static ClientSettings current;

    @SerializedName("minimap")
    boolean minimap = true;
    @SerializedName("minimap_when")
    private MinimapWhen minimapWhen = MinimapWhen.INVENTORY;
    @SerializedName("minimap_corner")
    private MinimapCorner minimapCorner = MinimapCorner.TOP_RIGHT;
    @SerializedName("minimap_size")
    private int minimapSize = 96;
    @SerializedName("minimap_zoom")
    private int minimapZoom = DEFAULT_ZOOM;
    @SerializedName("minimap_turns")
    boolean minimapTurns = false;
    @SerializedName("minimap_coordinates")
    boolean minimapCoordinates = true;
    @SerializedName("minimap_biome")
    boolean minimapBiome = false;
    @SerializedName("minimap_marks")
    boolean minimapMarks = true;
    @SerializedName("minimap_creatures")
    boolean minimapCreatures = false;
    @SerializedName("mark_names")
    boolean markNames = true;
    /** The name of the quill, on the map screen and in the atlas's tooltip. */
    @SerializedName("quill_name")
    boolean quillName = true;
    /** Whether the mark that was made last was public, for the next one. */
    @SerializedName("new_marks_public")
    private boolean newMarksPublic = false;
    @SerializedName("tracked_marks")
    private Set<UUID> trackedMarks = new HashSet<>();
    @SerializedName("settings_look")
    private SettingsStyle settingsLook = SettingsStyle.HOUSE;
    @SerializedName("settings_light")
    private boolean settingsLight = false;
    @SerializedName("settings_accent")
    private Accent settingsAccent = Accent.BLUE;

    public static ClientSettings get() {
        if (current == null) {
            current = load();
        }
        return current;
    }

    /** Here and below, a name in the file that means nothing is read as null. */
    public MinimapWhen minimapWhen() {
        return minimapWhen != null ? minimapWhen : MinimapWhen.INVENTORY;
    }

    void setMinimapWhen(MinimapWhen when) {
        minimapWhen = when;
    }

    public MinimapCorner minimapCorner() {
        return minimapCorner != null ? minimapCorner : MinimapCorner.TOP_RIGHT;
    }

    void setMinimapCorner(MinimapCorner corner) {
        minimapCorner = corner;
    }

    public int minimapSize() {
        return Math.clamp(minimapSize, SMALLEST_MINIMAP, LARGEST_MINIMAP);
    }

    void setMinimapSize(int size) {
        minimapSize = size;
    }

    public double minimapBlocksPerPixel() {
        return ZOOMS[Math.clamp(minimapZoom, 0, ZOOMS.length - 1)];
    }

    void zoomMinimap(int steps) {
        minimapZoom = Math.clamp(minimapZoom + steps, 0, ZOOMS.length - 1);
        save();
    }

    public boolean showsMinimap() {
        return minimap;
    }

    public boolean minimapTurns() {
        return minimapTurns;
    }

    public boolean minimapCoordinates() {
        return minimapCoordinates;
    }

    public boolean minimapBiome() {
        return minimapBiome;
    }

    public boolean minimapMarks() {
        return minimapMarks;
    }

    public boolean minimapCreatures() {
        return minimapCreatures;
    }

    public boolean markNames() {
        return markNames;
    }

    public boolean showsQuillName() {
        return quillName;
    }

    public boolean newMarksPublic() {
        return newMarksPublic;
    }

    public void setNewMarksPublic(boolean isPublic) {
        if (newMarksPublic != isPublic) {
            newMarksPublic = isPublic;
            save();
        }
    }

    /** The minimap points to a tracked mark even when it is far away. */
    public boolean isTracked(UUID mark) {
        return trackedMarks != null && trackedMarks.contains(mark);
    }

    public void toggleTracked(UUID mark) {
        if (trackedMarks == null) {
            trackedMarks = new HashSet<>();
        }
        if (!trackedMarks.remove(mark)) {
            trackedMarks.add(mark);
        }
        save();
    }

    @Override
    public SettingsStyle style() {
        return settingsLook != null ? settingsLook : SettingsStyle.HOUSE;
    }

    @Override
    public void setStyle(SettingsStyle style) {
        settingsLook = style;
    }

    @Override
    public boolean light() {
        return settingsLight;
    }

    @Override
    public void setLight(boolean light) {
        settingsLight = light;
    }

    @Override
    public Accent accent() {
        return settingsAccent != null ? settingsAccent : Accent.BLUE;
    }

    @Override
    public void setAccent(Accent accent) {
        settingsAccent = accent;
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("waybook-client.json");
    }

    private static ClientSettings load() {
        ClientSettings settings = new ClientSettings();
        if (Files.isRegularFile(file())) {
            try {
                ClientSettings read = GSON.fromJson(Files.readString(file()), ClientSettings.class);
                return read != null ? read : settings;
            } catch (IOException | JsonParseException failure) {
                Waybook.LOGGER.warn("Couldn't read {}; using the defaults", file(), failure);
                return settings;
            }
        }
        settings.save();
        return settings;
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
