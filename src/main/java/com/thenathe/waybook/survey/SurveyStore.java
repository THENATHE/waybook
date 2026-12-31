package com.thenathe.waybook.survey;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import com.thenathe.waybook.Waybook;
import com.thenathe.waybook.mark.Banners;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;

/** The surveys and banners of a world, in {@code data/waybook} of its folder. */
public final class SurveyStore implements AutoCloseable {
    private static final int SAVE_INTERVAL_TICKS = 20 * 30;

    private final Path folder;
    private final LongSupplier clock;
    private final IntSupplier worldSeconds;
    private final Function<MapId, @Nullable MapItemSavedData> maps;
    private final DynamicOps<Tag> itemOps;
    private final SurveyFiles files = new SurveyFiles("Waybook writer");
    private final Map<UUID, Survey> surveys = new HashMap<>();
    private final Banners banners;
    private final UUID worldId;
    private int revision;

    /** What is being merged, and which groups of tiles are left of the first. One group is done per tick. */
    private final Deque<Merge> merges = new ArrayDeque<>();
    private @Nullable Deque<TileKey> groupsLeft;

    public SurveyStore(MinecraftServer server) {
        this(server.getWorldPath(LevelResource.ROOT).resolve("data/waybook"), server::getTickCount,
                () -> (int) (server.overworld().getGameTime() / 20), map -> server.overworld().getMapData(map),
                RegistryOps.create(NbtOps.INSTANCE, server.registryAccess()));
    }

    /**
     * @param clock the time in ticks since the start
     * @param worldSeconds the age of the world
     */
    SurveyStore(Path folder, LongSupplier clock, IntSupplier worldSeconds, Function<MapId, @Nullable MapItemSavedData> maps, DynamicOps<Tag> itemOps) {
        this.folder = folder;
        this.clock = clock;
        this.worldSeconds = worldSeconds;
        this.maps = maps;
        this.itemOps = itemOps;
        this.banners = new Banners(folder.resolve("banners.json"), files);
        UUID savedId = readJson("world.json", UUIDUtil.STRING_CODEC);
        this.worldId = savedId != null ? savedId : UUID.randomUUID();
        if (savedId == null) {
            writeJson("world.json", UUIDUtil.STRING_CODEC, worldId);
        }
        List<Merge> unfinished = readJson("merges.json", Merge.CODEC.listOf());
        if (unfinished != null) {
            merges.addAll(unfinished);
        }
    }

    private <T> @Nullable T readJson(String name, Codec<T> codec) {
        Path file = folder.resolve(name);
        try {
            byte[] content = files.read(file);
            return content == null ? null : codec.parse(JsonOps.INSTANCE, JsonParser.parseString(new String(content, StandardCharsets.UTF_8))).getOrThrow();
        } catch (IOException | RuntimeException failure) {
            SurveyFiles.putAside(file, failure);
            return null;
        }
    }

    private <T> void writeJson(String name, Codec<T> codec, T value) {
        String json = Waybook.GSON.toJson(codec.encodeStart(JsonOps.INSTANCE, value).getOrThrow());
        files.write(folder.resolve(name), json.getBytes(StandardCharsets.UTF_8), false);
    }

    /** Tells this world from others, for what players keep of it on their own computers. */
    public UUID worldId() {
        return worldId;
    }

    public Banners banners() {
        return banners;
    }

    public Survey get(UUID id) {
        Survey survey = surveys.get(id);
        if (survey == null) {
            survey = new Survey(id, folder.resolve(id.toString()), files, this);
            surveys.put(id, survey);
        }
        return survey;
    }

    /** Goes up with every change to anything, so that a tile that was unloaded and read again counts as new. */
    int nextRevision() {
        return ++revision;
    }

    long now() {
        return clock.getAsLong();
    }

    int worldSeconds() {
        return worldSeconds.getAsInt();
    }

    DynamicOps<Tag> itemOps() {
        return itemOps;
    }

    /** Copies explored pixels of a square to the map that shows the same tile. */
    void copyToMap(Tile tile, MapId map, int left, int top, int width) {
        MapItemSavedData data = maps.apply(map);
        if (data == null) {
            return;
        }
        for (int z = top; z < top + width; z++) {
            for (int x = left; x < left + width; x++) {
                byte color = tile.get(x, z);
                if (!Tile.isBlank(color)) {
                    data.updateColor(x, z, color);
                }
            }
        }
    }

    // Merging

    /** What the atlas knows goes to everyone with its quill. The atlas gets the rest when the quill is taken out. */
    public void join(UUID atlas, UUID group) {
        merge(new Merge(atlas, group, Merge.Kind.JOIN));
    }

    public void leave(UUID atlas, UUID group) {
        merge(new Merge(group, atlas, Merge.Kind.LEAVE));
    }

    /** The other atlas is gone after this, so everything in it moves. */
    public void combine(UUID atlas, UUID other) {
        if (!atlas.equals(other)) {
            get(atlas).storedMaps().moveAllFrom(get(other).storedMaps());
            merge(new Merge(other, atlas, Merge.Kind.COMBINE));
        }
    }

    /** The land and the public marks, once. */
    public void copy(UUID atlas, UUID original) {
        merge(new Merge(original, atlas, Merge.Kind.COPY));
    }

    private void merge(Merge merge) {
        merges.add(merge);
        saveMerges();
    }

    private void saveMerges() {
        writeJson("merges.json", Merge.CODEC.listOf(), List.copyOf(merges));
    }

    boolean isMerging() {
        return !merges.isEmpty();
    }

    /** A large survey would stop the game for a moment if it was added all at once. */
    private void continueMerging() {
        Merge merge = merges.peek();
        if (merge == null) {
            return;
        }
        Survey source = get(merge.from());
        Survey target = get(merge.to());
        if (groupsLeft == null) {
            merge.addContents(source, target);
            // The finest first, since the others are drawn from it.
            groupsLeft = new ArrayDeque<>(source.savedGroups().stream().sorted((a, b) -> Integer.compare(a.scale(), b.scale())).toList());
        }
        TileKey group = groupsLeft.poll();
        if (group != null) {
            target.absorb(source, group);
        }
        if (groupsLeft.isEmpty()) {
            groupsLeft = null;
            merges.remove();
            // In this order, so that a crash in between only means that it is done again.
            target.save();
            saveMerges();
        }
    }

    // Saving

    public void tick() {
        continueMerging();
        if (now() % SAVE_INTERVAL_TICKS == 0) {
            save();
            surveys.values().forEach(Survey::forgetIdle);
            surveys.values().removeIf(Survey::isIdle);
        }
    }

    private void save() {
        List.copyOf(surveys.values()).forEach(Survey::save);
        banners.save();
    }

    /** For when the world and its players are saved. */
    public void saveWithPlayers() {
        save();
        surveys.values().forEach(Survey::saveStoredMaps);
    }

    /** For when a single player is saved, with the atlases that they carry. */
    public void saveWithPlayer(Collection<UUID> atlases) {
        atlases.forEach(atlas -> get(atlas).saveStoredMaps());
    }

    @Override
    public void close() {
        saveWithPlayers();
        files.close();
    }
}
