package com.thenathe.waybook.client.map;

import com.thenathe.waybook.Waybook;
import com.thenathe.waybook.survey.SurveyFiles;
import com.thenathe.waybook.survey.TileGroup;
import com.thenathe.waybook.survey.TileKey;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

/**
 * The tiles of one survey as this client last saw them. On a server they are also kept in files, so that the map is there at
 * once the next time and the server only has to send what has changed since.
 */
public final class TileCache {
    private static @Nullable SurveyFiles files;

    private final @Nullable Path folder;
    /** Null while the file is being read. */
    private final Map<TileKey, @Nullable TileGroup> groups = new HashMap<>();

    /** @param folder where the files are, or null to keep none */
    TileCache(@Nullable Path folder) {
        this.folder = folder;
    }

    private static SurveyFiles files() {
        if (files == null) {
            files = new SurveyFiles("Waybook cache writer");
        }
        return files;
    }

    /** Waits until everything has been written. */
    public static void closeFiles() {
        if (files != null) {
            files.close();
            files = null;
        }
    }

    /** The group that a tile is in, or null if it takes a moment to read it. */
    @Nullable TileGroup groupOf(TileKey tile) {
        TileKey key = TileGroup.keyOf(tile);
        if (groups.containsKey(key)) {
            return groups.get(key);
        }
        Path file = fileOf(key);
        if (file == null) {
            groups.put(key, new TileGroup());
            return groups.get(key);
        }
        groups.put(key, null);
        files().run(() -> {
            TileGroup read = read(file);
            Minecraft.getInstance().execute(() -> groups.replace(key, read));
        });
        return null;
    }

    private static TileGroup read(Path file) {
        try {
            byte[] content = files().read(file);
            return content != null ? TileGroup.read(content, 0) : new TileGroup();
        } catch (IOException | RuntimeException failure) {
            Waybook.LOGGER.warn("Couldn't read {}; the server will send it again", file, failure);
            return new TileGroup();
        }
    }

    /** The names of worlds come from the server, which must not get to choose any place on this computer. */
    private @Nullable Path fileOf(TileKey group) {
        if (folder == null) {
            return null;
        }
        Path file = TileGroup.fileIn(folder, group).normalize();
        return file.startsWith(folder) ? file : null;
    }

    void save() {
        groups.forEach((key, group) -> {
            if (group != null && group.dirty) {
                Path file = fileOf(key);
                if (file != null) {
                    files().write(file, group.write(), true);
                }
                group.dirty = false;
            }
        });
    }

    /** Lets go of groups without any tile in use. They must have been saved. */
    void forgetUnused(Set<TileKey> used) {
        Set<TileKey> kept = new HashSet<>();
        used.forEach(tile -> kept.add(TileGroup.keyOf(tile)));
        groups.entrySet().removeIf(entry -> entry.getValue() != null && !entry.getValue().dirty && !kept.contains(entry.getKey()));
    }
}
