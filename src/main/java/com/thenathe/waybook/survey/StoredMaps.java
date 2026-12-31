package com.thenathe.waybook.survey;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapId;
import org.jspecify.annotations.Nullable;

/**
 * The maps that are kept in an atlas. They are saved with the world and not on the item, which would grow far too large to
 * send to players. What a map shows is noted when it is put in, so that listing them never loads the maps themselves.
 */
public final class StoredMaps {
    /** Filled and empty ones together. With the quill, that makes 16384 things in an atlas. */
    public static final int MOST = 16383;

    /** One map, just as it was put in, and what it shows. */
    public record Entry(ItemStackTemplate item, ResourceKey<Level> dimension, int scale, int centerX, int centerZ, boolean locked) {
        private static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ItemStackTemplate.CODEC.fieldOf("item").forGetter(Entry::item),
                Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(Entry::dimension),
                Codec.INT.fieldOf("scale").forGetter(Entry::scale),
                Codec.INT.fieldOf("x").forGetter(Entry::centerX),
                Codec.INT.fieldOf("z").forGetter(Entry::centerZ),
                Codec.BOOL.fieldOf("locked").forGetter(Entry::locked)
        ).apply(instance, Entry::new));

        public MapId id() {
            return item.get(DataComponents.MAP_ID);
        }
    }

    private record Contents(List<Entry> maps, int empty) {
        private static final Codec<Contents> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Entry.CODEC.listOf().fieldOf("maps").forGetter(Contents::maps),
                Codec.INT.optionalFieldOf("empty", 0).forGetter(Contents::empty)
        ).apply(instance, Contents::new));
    }

    private final Path file;
    private final SurveyFiles files;
    private final DynamicOps<Tag> ops;
    /** By a number that each gets when it is put in, so that copies of the same map can be told apart. */
    private final NavigableMap<Integer, Entry> maps = new TreeMap<>();
    private int next = 1;
    private int empty;
    private int version = 1;
    private boolean dirty;

    StoredMaps(Path file, SurveyFiles files, DynamicOps<Tag> ops) {
        this.file = file;
        this.files = files;
        this.ops = ops;
        try {
            byte[] content = files.read(file);
            if (content != null) {
                CompoundTag tag = NbtIo.read(new DataInputStream(new ByteArrayInputStream(content)));
                Contents contents = Contents.CODEC.parse(ops, tag).getOrThrow();
                contents.maps().forEach(map -> maps.put(next++, map));
                empty = contents.empty();
            }
        } catch (IOException | RuntimeException failure) {
            SurveyFiles.putAside(file, failure);
        }
    }

    public NavigableMap<Integer, Entry> maps() {
        return maps;
    }

    public int empty() {
        return empty;
    }

    public boolean isFull() {
        return count() >= MOST;
    }

    public int count() {
        return maps.size() + empty;
    }

    /** Goes up with every change. */
    public int version() {
        return version;
    }

    public void add(Entry map) {
        maps.put(next++, map);
        changed();
    }

    public @Nullable Entry take(int number) {
        Entry taken = maps.remove(number);
        if (taken != null) {
            changed();
        }
        return taken;
    }

    public void addEmpty(int count) {
        empty += count;
        changed();
    }

    /** As many as there are, up to the given number. */
    public int takeEmpty(int most) {
        int taken = Math.min(most, empty);
        if (taken > 0) {
            empty -= taken;
            changed();
        }
        return taken;
    }

    /** Leaves nothing in the other. */
    void moveAllFrom(StoredMaps other) {
        other.maps.values().forEach(this::add);
        addEmpty(other.empty);
        other.maps.clear();
        other.empty = 0;
        other.changed();
    }

    private void changed() {
        version++;
        dirty = true;
    }

    boolean isDirty() {
        return dirty;
    }

    void save() {
        if (dirty) {
            // With thousands of maps, putting this together would hold up the game.
            Contents contents = new Contents(List.copyOf(maps.values()), empty);
            files.write(file, () -> write(contents), true);
            dirty = false;
        }
    }

    private byte[] write(Contents contents) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            NbtIo.write((CompoundTag) Contents.CODEC.encodeStart(ops, contents).getOrThrow(), new DataOutputStream(bytes));
        } catch (IOException impossible) {
            throw new UncheckedIOException(impossible);
        }
        return bytes.toByteArray();
    }
}
