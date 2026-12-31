package com.thenathe.waybook.survey;

import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.thenathe.waybook.Waybook;
import com.thenathe.waybook.mark.Mark;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapId;
import org.jspecify.annotations.Nullable;

/**
 * Everything that is known to one atlas, or to everyone who has the same quill in theirs: what they have seen, at every scale,
 * and the marks on it. Only the server thread uses it.
 */
public final class Survey {
    public static final int MOST_MARKS = 2048;
    private static final long IDLE_TICKS = 20 * 60;
    private static final int CHUNK_WIDTH = 16;
    /** That a chunk was seen again without any change is only noted after this long, to save writing. */
    private static final int SEEN_AGAIN_SECONDS = 300;

    /** Real maps that show an area of this survey and are kept up to date with it. */
    private record Link(TileKey tile, List<MapId> maps) {
        private static final Codec<TileKey> TILE_CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(TileKey::dimension),
                Codec.INT.fieldOf("layer").forGetter(TileKey::layer),
                Codec.INT.fieldOf("scale").forGetter(TileKey::scale),
                Codec.INT.fieldOf("x").forGetter(TileKey::x),
                Codec.INT.fieldOf("z").forGetter(TileKey::z)
        ).apply(instance, TileKey::new));
        private static final Codec<Link> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                TILE_CODEC.fieldOf("tile").forGetter(Link::tile),
                MapId.CODEC.listOf().fieldOf("maps").forGetter(Link::maps)
        ).apply(instance, Link::new));
    }

    /** What the file next to the tiles holds. */
    private record Contents(List<Mark> marks, List<Link> links, List<Link> prints) {
        private static final Codec<Contents> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Mark.CODEC.listOf().optionalFieldOf("marks", List.of()).forGetter(Contents::marks),
                Link.CODEC.listOf().optionalFieldOf("linked_maps", List.of()).forGetter(Contents::links),
                Link.CODEC.listOf().optionalFieldOf("prints", List.of()).forGetter(Contents::prints)
        ).apply(instance, Contents::new));
    }

    private final UUID id;
    private final Path folder;
    private final SurveyFiles files;
    private final SurveyStore store;
    private final Map<TileKey, TileGroup> groups = new HashMap<>();
    private final Map<UUID, Mark> marks = new LinkedHashMap<>();
    private final Map<TileKey, Set<MapId>> links = new HashMap<>();
    /** The one map of each tile that printing it gives. */
    private final Map<TileKey, MapId> prints = new HashMap<>();
    private @Nullable StoredMaps storedMaps;
    private boolean contentsDirty;
    private int marksRevision;
    private long lastUsed;

    Survey(UUID id, Path folder, SurveyFiles files, SurveyStore store) {
        this.id = id;
        this.folder = folder;
        this.files = files;
        this.store = store;
        this.marksRevision = store.nextRevision();
        readContents();
    }

    public UUID id() {
        return id;
    }

    // Tiles

    /** Null if the dimension's name leads out of this survey's folder. Clients name the dimensions that they ask for. */
    private @Nullable Path fileOf(TileKey group) {
        Path file = TileGroup.fileIn(folder, group).normalize();
        return file.startsWith(folder.normalize()) ? file : null;
    }

    private TileGroup group(TileKey tile) {
        TileKey key = TileGroup.keyOf(tile);
        TileGroup group = groups.get(key);
        if (group == null) {
            group = load(fileOf(key));
            groups.put(key, group);
        }
        group.lastUsed = store.now();
        lastUsed = store.now();
        return group;
    }

    private TileGroup load(@Nullable Path file) {
        if (file == null) {
            return new TileGroup();
        }
        try {
            byte[] content = files.read(file);
            if (content != null) {
                return TileGroup.read(content, store.nextRevision());
            }
        } catch (IOException | RuntimeException failure) {
            SurveyFiles.putAside(file, failure);
        }
        return new TileGroup();
    }

    /** Whether looking at this tile is quick because its file has been read already. */
    public boolean isLoaded(TileKey tile) {
        return groups.containsKey(TileGroup.keyOf(tile));
    }

    public @Nullable Tile tile(TileKey key) {
        return group(key).get(key.x(), key.z());
    }

    private Tile tileOrNew(TileKey key) {
        return group(key).getOrCreate(key.x(), key.z());
    }

    private Tile tileToPaint(TileKey key) {
        group(key).dirty = true;
        return tileOrNew(key);
    }

    /**
     * Takes in how a chunk looks now, at every scale. Unexplored pixels among the colors change nothing.
     *
     * @param colors 16 by 16 packed colors, row by row from the north-west
     */
    public void paintChunk(ResourceKey<Level> dimension, int layer, int chunkX, int chunkZ, byte[] colors) {
        paintChunk(dimension, layer, chunkX, chunkZ, colors, store.worldSeconds());
    }

    private void paintChunk(ResourceKey<Level> dimension, int layer, int chunkX, int chunkZ, byte[] colors, int seen) {
        int pixelX = TileKey.pixel(chunkX * CHUNK_WIDTH, 0);
        int pixelZ = TileKey.pixel(chunkZ * CHUNK_WIDTH, 0);
        TileKey key = new TileKey(dimension, layer, 0, Math.floorDiv(pixelX, TileKey.SIZE), Math.floorDiv(pixelZ, TileKey.SIZE));
        Tile tile = tileOrNew(key);
        int left = Math.floorMod(pixelX, TileKey.SIZE);
        int top = Math.floorMod(pixelZ, TileKey.SIZE);
        int revision = store.nextRevision();
        boolean changed = false;
        for (int z = 0; z < CHUNK_WIDTH; z++) {
            for (int x = 0; x < CHUNK_WIDTH; x++) {
                byte color = colors[x + z * CHUNK_WIDTH];
                if (!Tile.isBlank(color)) {
                    changed |= tile.set(left + x, top + z, color, revision);
                }
            }
        }
        int chunk = left / CHUNK_WIDTH + top / CHUNK_WIDTH * (TileKey.SIZE / CHUNK_WIDTH);
        if (seen != tile.seen(chunk) && (changed || seen - tile.seen(chunk) > SEEN_AGAIN_SECONDS)) {
            tile.setSeen(chunk, seen);
            group(key).dirty = true;
        }
        int width = CHUNK_WIDTH;
        while (changed) {
            group(key).dirty = true;
            updateLinkedMaps(key, tile, left, top, width);
            if (key.scale() == TileKey.COARSEST_SCALE) {
                break;
            }
            TileKey coarserKey = key.coarser();
            Tile coarser = tileOrNew(coarserKey);
            int coarserLeft = left / 2 + (key.x() & 1) * TileKey.SIZE / 2;
            int coarserTop = top / 2 + (key.z() & 1) * TileKey.SIZE / 2;
            width /= 2;
            changed = false;
            for (int z = 0; z < width; z++) {
                for (int x = 0; x < width; x++) {
                    byte color = tile.average(left + 2 * x, top + 2 * z);
                    if (!Tile.isBlank(color)) {
                        changed |= coarser.set(coarserLeft + x, coarserTop + z, color, revision);
                    }
                }
            }
            key = coarserKey;
            tile = coarser;
            left = coarserLeft;
            top = coarserTop;
        }
    }

    /** Takes over the parts of a map that haven't been seen yet. The rest is newer here than on the map. */
    public void fillFrom(TileKey key, byte[] colors) {
        int revision = store.nextRevision();
        Tile tile = tileToPaint(key);
        for (int index = 0; index < Tile.AREA; index++) {
            int x = index % TileKey.SIZE;
            int z = index / TileKey.SIZE;
            if (!Tile.isBlank(colors[index]) && Tile.isBlank(tile.get(x, z))) {
                tile.set(x, z, colors[index], revision);
            }
        }
        while (key.scale() < TileKey.COARSEST_SCALE) {
            TileKey coarserKey = key.coarser();
            Tile coarser = tileToPaint(coarserKey);
            int left = (key.x() & 1) * TileKey.SIZE / 2;
            int top = (key.z() & 1) * TileKey.SIZE / 2;
            for (int z = 0; z < TileKey.SIZE / 2; z++) {
                for (int x = 0; x < TileKey.SIZE / 2; x++) {
                    byte color = tile.average(2 * x, 2 * z);
                    if (!Tile.isBlank(color) && Tile.isBlank(coarser.get(left + x, top + z))) {
                        coarser.set(left + x, top + z, color, revision);
                    }
                }
            }
            key = coarserKey;
            tile = coarser;
        }
    }

    // Real maps

    /** From now on, changes in this tile also go to the map. */
    public void link(TileKey tile, MapId map) {
        if (links.computeIfAbsent(tile, unused -> new HashSet<>()).add(map)) {
            contentsDirty = true;
        }
    }

    /** Copies everything known of a tile to a map of it. */
    public void refreshMap(TileKey key, MapId map) {
        Tile tile = tile(key);
        if (tile != null) {
            store.copyToMap(tile, map, 0, 0, TileKey.SIZE);
        }
    }

    private void updateLinkedMaps(TileKey key, Tile tile, int left, int top, int width) {
        Set<MapId> maps = links.get(key);
        if (maps != null) {
            maps.forEach(map -> store.copyToMap(tile, map, left, top, width));
        }
    }

    /** The map that printing this tile gives, if there is one. */
    public @Nullable MapId printOf(TileKey tile) {
        return prints.get(tile);
    }

    public void rememberPrint(TileKey tile, MapId map) {
        if (!map.equals(prints.put(tile, map))) {
            contentsDirty = true;
        }
    }

    /** The maps that are kept in the atlas. */
    public StoredMaps storedMaps() {
        if (storedMaps == null) {
            storedMaps = new StoredMaps(folder.resolve("maps.dat"), files, store.itemOps());
        }
        lastUsed = store.now();
        return storedMaps;
    }

    // Marks

    public Collection<Mark> marks() {
        lastUsed = store.now();
        return marks.values();
    }

    public int marksRevision() {
        return marksRevision;
    }

    /** False if there are too many marks already. */
    public boolean putMark(Mark mark) {
        if (!marks.containsKey(mark.id()) && marks.size() >= MOST_MARKS) {
            return false;
        }
        if (!mark.equals(marks.put(mark.id(), mark))) {
            marksChanged();
        }
        return true;
    }

    public @Nullable Mark mark(UUID mark) {
        return marks.get(mark);
    }

    public void removeMark(UUID mark) {
        if (marks.remove(mark) != null) {
            marksChanged();
        }
    }

    private void marksChanged() {
        contentsDirty = true;
        marksRevision = store.nextRevision();
    }

    // Combining and saving

    /** Takes over the public marks of another, or all of them. Marks that are here already stay as they are. */
    void addMarks(Survey other, boolean withPrivate) {
        other.marks.values().stream().filter(mark -> withPrivate || mark.isPublic()).filter(mark -> !marks.containsKey(mark.id())).forEach(this::putMark);
    }

    /** For marks that now belong to the group. Those it had no room for stay. */
    void removePublicMarksIn(Survey other) {
        if (marks.values().removeIf(mark -> mark.isPublic() && other.marks.containsKey(mark.id()))) {
            marksChanged();
        }
    }

    /** From now on, the maps that follow the other survey follow this one too. */
    void addLinks(Survey other) {
        other.links.forEach((tile, maps) -> maps.forEach(map -> link(tile, map)));
    }

    /** For an atlas that becomes part of this one. */
    void addPrints(Survey other) {
        other.prints.forEach((tile, map) -> {
            if (!prints.containsKey(tile)) {
                rememberPrint(tile, map);
            }
        });
    }

    /** Takes over what another survey has seen in one group of tiles and this one hasn't, or has seen longer ago. */
    void absorb(Survey other, TileKey groupKey) {
        TileGroup group = other.groups.get(groupKey);
        if (group == null) {
            group = other.load(other.fileOf(groupKey));
        }
        for (int index = 0; index < TileGroup.WIDTH * TileGroup.WIDTH; index++) {
            int x = (groupKey.x() << TileGroup.WIDTH_BITS) + index % TileGroup.WIDTH;
            int z = (groupKey.z() << TileGroup.WIDTH_BITS) + index / TileGroup.WIDTH;
            Tile theirs = group.get(x, z);
            if (theirs == null) {
                continue;
            }
            TileKey key = new TileKey(groupKey.dimension(), groupKey.layer(), groupKey.scale(), x, z);
            if (key.scale() == 0) {
                for (int chunk = 0; chunk < Tile.CHUNKS; chunk++) {
                    absorbChunk(key, theirs, chunk);
                }
            } else {
                fillTile(tileToPaint(key), theirs);
            }
        }
    }

    private void absorbChunk(TileKey key, Tile theirs, int chunk) {
        Tile mine = tile(key);
        int left = chunk % (TileKey.SIZE / CHUNK_WIDTH) * CHUNK_WIDTH;
        int top = chunk / (TileKey.SIZE / CHUNK_WIDTH) * CHUNK_WIDTH;
        boolean isNewer = mine == null || theirs.seen(chunk) > mine.seen(chunk);
        byte[] colors = new byte[CHUNK_WIDTH * CHUNK_WIDTH];
        boolean anything = false;
        for (int index = 0; index < colors.length; index++) {
            int x = left + index % CHUNK_WIDTH;
            int z = top + index / CHUNK_WIDTH;
            if (!Tile.isBlank(theirs.get(x, z)) && (isNewer || Tile.isBlank(mine.get(x, z)))) {
                colors[index] = theirs.get(x, z);
                anything = true;
            }
        }
        if (anything) {
            paintChunk(key.dimension(), key.layer(), key.originX() + left >> 4, key.originZ() + top >> 4, colors,
                    isNewer ? theirs.seen(chunk) : mine.seen(chunk));
        }
    }

    private void fillTile(Tile tile, Tile theirs) {
        int revision = store.nextRevision();
        for (int z = 0; z < TileKey.SIZE; z++) {
            for (int x = 0; x < TileKey.SIZE; x++) {
                if (Tile.isBlank(tile.get(x, z)) && !Tile.isBlank(theirs.get(x, z))) {
                    tile.set(x, z, theirs.get(x, z), revision);
                }
            }
        }
    }

    /** The groups in files or in memory, each once. */
    Set<TileKey> savedGroups() {
        Set<TileKey> found = new HashSet<>(groups.keySet());
        if (!Files.isDirectory(folder)) {
            return found;
        }
        try (Stream<Path> paths = Files.walk(folder)) {
            paths.filter(path -> path.toString().endsWith(".tiles")).map(this::groupOf).forEach(found::add);
        } catch (IOException failure) {
            Waybook.LOGGER.error("Couldn't look through {}", folder, failure);
        }
        return found;
    }

    private TileKey groupOf(Path file) {
        Path path = folder.relativize(file);
        int parts = path.getNameCount();
        String[] position = path.getFileName().toString().split("\\.");
        int scale = Integer.parseInt(path.getName(parts - 2).toString().substring("scale".length()));
        String layer = path.getName(parts - 3).toString();
        // A dimension's path can have slashes of its own.
        List<String> dimensionPath = new ArrayList<>();
        path.subpath(1, parts - 3).forEach(part -> dimensionPath.add(part.toString()));
        Identifier dimension = Identifier.fromNamespaceAndPath(path.getName(0).toString(), String.join("/", dimensionPath));
        return new TileKey(ResourceKey.create(Registries.DIMENSION, dimension),
                layer.equals("surface") ? Layers.SURFACE : Integer.parseInt(layer.substring("band".length())), scale,
                Integer.parseInt(position[0]), Integer.parseInt(position[1]));
    }

    private Path contentsFile() {
        return folder.resolve("atlas.json");
    }

    private void readContents() {
        try {
            byte[] content = files.read(contentsFile());
            if (content == null) {
                return;
            }
            Contents contents = Contents.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(new String(content, StandardCharsets.UTF_8)))
                    .getOrThrow(JsonParseException::new);
            for (Mark mark : contents.marks()) {
                if (mark.kind() == Mark.Kind.BANNER) {
                    // They were in each atlas before they were on everybody's map.
                    store.banners().put(mark);
                    contentsDirty = true;
                } else {
                    marks.put(mark.id(), mark);
                }
            }
            contents.links().forEach(link -> links.put(link.tile(), new HashSet<>(link.maps())));
            contents.prints().forEach(print -> print.maps().forEach(map -> prints.put(print.tile(), map)));
        } catch (IOException | RuntimeException failure) {
            SurveyFiles.putAside(contentsFile(), failure);
        }
    }

    void save() {
        if (contentsDirty) {
            List<Link> savedLinks = links.entrySet().stream().map(entry -> new Link(entry.getKey(), List.copyOf(entry.getValue()))).toList();
            Contents contents = new Contents(List.copyOf(marks.values()), savedLinks,
                    prints.entrySet().stream().map(entry -> new Link(entry.getKey(), List.of(entry.getValue()))).toList());
            // With thousands of maps in the atlas, writing this out takes far longer than a tick.
            files.write(contentsFile(), () -> encode(contents), false);
            contentsDirty = false;
        }
        groups.forEach((key, group) -> {
            Path file = fileOf(key);
            if (group.dirty && file != null) {
                files.write(file, group.write(), true);
            }
            group.dirty = false;
        });
    }

    private static byte[] encode(Contents contents) {
        String json = Waybook.GSON.toJson(Contents.CODEC.encodeStart(JsonOps.INSTANCE, contents).getOrThrow());
        return json.getBytes(StandardCharsets.UTF_8);
    }

    /** The stored maps are saved exactly when players are, so that none is lost or doubled if the game crashes in between. */
    void saveStoredMaps() {
        if (storedMaps != null) {
            storedMaps.save();
        }
    }

    /** Forgets tiles that nobody has looked at for a while. Everything must have been saved. */
    void forgetIdle() {
        groups.values().removeIf(group -> !group.dirty && store.now() - group.lastUsed > IDLE_TICKS);
    }

    boolean isIdle() {
        return groups.isEmpty() && !contentsDirty && (storedMaps == null || !storedMaps.isDirty()) && store.now() - lastUsed > IDLE_TICKS;
    }
}
