package com.thenathe.waybook.mark;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.thenathe.waybook.Waybook;
import com.thenathe.waybook.survey.SurveyFiles;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapBanner;

/**
 * The banners of a world that are on everybody's map, whether they have been there or not. Every banner that someone named is
 * one, and so are those without a name that were marked with an atlas.
 */
public final class Banners {
    private static final int TRIES = 20;
    private static final Codec<List<Mark>> CODEC = Mark.CODEC.listOf();

    private final Path file;
    private final SurveyFiles files;
    private final Map<UUID, Mark> marks = new LinkedHashMap<>();
    /** Where a banner came, went or was loaded. Its name isn't there yet when the game says so, so it is looked at later. */
    private final Map<GlobalPos, Integer> toCheck = new LinkedHashMap<>();
    private Iterator<Mark> inspection = Collections.emptyIterator();
    private boolean dirty;
    private int revision = 1;

    public Banners(Path file, SurveyFiles files) {
        this.file = file;
        this.files = files;
        try {
            byte[] content = files.read(file);
            if (content != null) {
                CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(new String(content, StandardCharsets.UTF_8))).getOrThrow()
                        .forEach(mark -> marks.put(mark.id(), mark));
            }
        } catch (IOException | RuntimeException failure) {
            SurveyFiles.putAside(file, failure);
        }
    }

    public Collection<Mark> marks() {
        return marks.values();
    }

    /** Goes up with every change. */
    public int revision() {
        return revision;
    }

    /** The same banner always gets the same id, so it is never marked twice. */
    private static UUID idOf(ResourceKey<Level> dimension, BlockPos pos) {
        return UUID.nameUUIDFromBytes(("banner " + dimension.identifier() + " " + pos.toShortString()).getBytes(StandardCharsets.UTF_8));
    }

    public static Mark markOf(ResourceKey<Level> dimension, MapBanner banner) {
        BlockPos pos = banner.pos();
        String name = Mark.shorten(banner.name().map(Component::getString).orElse(""));
        return new Mark(idOf(dimension, pos), Mark.Kind.BANNER, dimension, pos.getX(), pos.getY(), pos.getZ(),
                banner.getDecoration().value().assetId(), 0xFFFFFF, name);
    }

    /** Those that come with a structure, such as an outpost's, have a translated name instead of one that somebody wrote. */
    private static boolean wasNamed(MapBanner banner) {
        return banner.name().filter(name -> name.getContents() instanceof PlainTextContents && !name.getString().isBlank()).isPresent();
    }

    public void put(Mark mark) {
        if (!mark.equals(marks.put(mark.id(), mark))) {
            changed();
        }
    }

    private void remove(UUID mark) {
        if (marks.remove(mark) != null) {
            changed();
        }
    }

    private void changed() {
        dirty = true;
        revision++;
    }

    /** Marks a banner without a name for everyone, or takes that back. False if it has a name, since then it always shows. */
    public boolean toggle(ServerLevel level, BlockPos pos) {
        MapBanner banner = MapBanner.fromWorld(level, pos);
        if (banner == null || wasNamed(banner)) {
            return false;
        }
        Mark mark = markOf(level.dimension(), banner);
        if (marks.containsKey(mark.id())) {
            remove(mark.id());
        } else {
            put(mark);
        }
        return true;
    }

    public void checkSoon(ServerLevel level, BlockPos pos) {
        toCheck.put(GlobalPos.of(level.dimension(), pos.immutable()), TRIES);
    }

    public void tick(MinecraftServer server) {
        Map<GlobalPos, Integer> now = new LinkedHashMap<>(toCheck);
        toCheck.clear();
        now.forEach((place, tries) -> {
            ServerLevel level = server.getLevel(place.dimension());
            if (level != null && level.isLoaded(place.pos())) {
                check(level, place.pos());
            } else if (tries > 1) {
                // Either its chunk isn't quite there yet, or it went out of sight with it and is still there.
                toCheck.put(place, tries - 1);
            }
        });
        inspectNext(server);
    }

    /** Looks at one after another all the time, for those that vanished without the game saying so. */
    private void inspectNext(MinecraftServer server) {
        if (!inspection.hasNext()) {
            inspection = List.copyOf(marks.values()).iterator();
        }
        if (inspection.hasNext()) {
            Mark mark = inspection.next();
            BlockPos pos = new BlockPos(mark.x(), mark.y(), mark.z());
            ServerLevel level = server.getLevel(mark.dimension());
            if (level != null && marks.containsKey(mark.id()) && level.isLoaded(pos)) {
                check(level, pos);
            }
        }
    }

    private void check(ServerLevel level, BlockPos pos) {
        MapBanner banner = MapBanner.fromWorld(level, pos);
        UUID id = idOf(level.dimension(), pos);
        if (banner == null) {
            remove(id);
        } else if (wasNamed(banner) || marks.containsKey(id)) {
            put(markOf(level.dimension(), banner));
        }
    }

    public void save() {
        if (dirty) {
            String json = Waybook.GSON.toJson(CODEC.encodeStart(JsonOps.INSTANCE, List.copyOf(marks.values())).getOrThrow());
            files.write(file, json.getBytes(StandardCharsets.UTF_8), false);
            dirty = false;
        }
    }
}
