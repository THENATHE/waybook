package com.thenathe.waybook.network;

import com.thenathe.waybook.Waybook;
import com.thenathe.waybook.WaybookConfig;
import com.thenathe.waybook.item.AtlasItem;
import com.thenathe.waybook.item.AtlasStorage;
import com.thenathe.waybook.mark.Banners;
import com.thenathe.waybook.mark.Mark;
import com.thenathe.waybook.network.WaybookPayloads.HoldersPayload;
import com.thenathe.waybook.network.WaybookPayloads.MarksPayload;
import com.thenathe.waybook.network.WaybookPayloads.StoredMap;
import com.thenathe.waybook.network.WaybookPayloads.StoredMapsPayload;
import com.thenathe.waybook.network.WaybookPayloads.TilePayload;
import com.thenathe.waybook.network.WaybookPayloads.WatchPayload;
import com.thenathe.waybook.network.WaybookPayloads.Watched;
import com.thenathe.waybook.survey.Layers;
import com.thenathe.waybook.survey.Sampler;
import com.thenathe.waybook.survey.StoredMaps;
import com.thenathe.waybook.survey.Survey;
import com.thenathe.waybook.survey.Tile;
import com.thenathe.waybook.survey.TileKey;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.IntPredicate;
import java.util.function.LongPredicate;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/** What the server keeps for a player while they are online: which chunks they mapped lately and which tiles they look at. */
public final class Explorer {
    /** How much of the map is sent to one player per tick, before the connection compresses it. */
    private static final int BYTES_PER_TICK = 48 * 1024;
    private static final int FILES_PER_TICK = 2;
    /** Caves are only mapped nearby, since nobody sees through the rock. */
    private static final int CAVE_RADIUS = 3;
    /** Chunks that were mapped less than this long ago aren't done again. */
    private static final int REST_TICKS = 40;
    /** With more times than this, those of chunks that are far away by now are dropped, so that a long journey doesn't fill the memory. */
    private static final int MOST_TIMES = 8192;
    private static final int KEPT_BEYOND_RADIUS = 2;

    private @Nullable UUID lastAtlas;
    /** Which atlas, world and layer the times below are for. */
    private @Nullable UUID mappedFor;
    private @Nullable ResourceKey<Level> mappedDimension;
    private int mappedLayer;
    private final Long2LongOpenHashMap mappedAt = new Long2LongOpenHashMap();

    private @Nullable UUID watchedAtlas;
    private @Nullable UUID watchedSurvey;
    private final Map<TileKey, Watched> watched = new LinkedHashMap<>();

    private final Map<UUID, Mark> marksSent = new HashMap<>();
    /** How things were when all marks had been sent. */
    private List<Integer> marksRevisions = List.of();
    private boolean marksReset = true;

    private @Nullable StoredMaps mapsSentOf;
    private int mapsVersion;
    private final IntSet mapsSent = new IntOpenHashSet();
    private int lastMapSent;

    private boolean holdersSent;
    private @Nullable BlockPos lectern;

    /** The atlas that the player had when they were last alive, which death doesn't change. */
    public @Nullable UUID lastAtlas() {
        return lastAtlas;
    }

    void setLastAtlas(@Nullable UUID atlas) {
        lastAtlas = atlas;
    }

    public void readAt(@Nullable BlockPos newLectern) {
        lectern = newLectern;
    }

    @Nullable BlockPos lectern() {
        return lectern;
    }

    // Mapping

    void explore(ServerPlayer player, Survey survey) {
        ServerLevel level = player.level();
        int layer = Layers.at(level, player.getBlockY());
        int chunks = WaybookConfig.get().chunksPerTick();
        int radius = WaybookConfig.get().viewRadius();
        boolean inCave = layer == Layers.SURFACE && WaybookConfig.get().mapCaves && isUnderground(player);
        if (inCave) {
            // Under the ground every other tick goes to the cave.
            if (level.getGameTime() % 2 == 0) {
                layer = Layers.band(level, player.getBlockY());
                radius = CAVE_RADIUS;
            }
        } else if (layer != Layers.SURFACE) {
            radius = Math.min(radius, 2 * CAVE_RADIUS);
        }
        startAnewIfElsewhere(survey.id(), level.dimension(), inCave ? Integer.MAX_VALUE : layer);
        if (mappedAt.size() > MOST_TIMES) {
            forgetFarChunks(mappedAt, player.chunkPosition().x(), player.chunkPosition().z(), WaybookConfig.get().viewRadius() + KEPT_BEYOND_RADIUS);
        }
        for (int count = 0; count < chunks; count++) {
            long next = nextChunk(player, layer, radius, level.getGameTime());
            if (next == ChunkPos.INVALID_CHUNK_POS) {
                return;
            }
            map(survey, level, layer, ChunkPos.getX(next), ChunkPos.getZ(next));
        }
    }

    private static boolean isUnderground(ServerPlayer player) {
        BlockPos pos = player.blockPosition();
        return player.getBlockY() < player.level().getSeaLevel() - 8 && !player.level().canSeeSky(pos.above());
    }

    private void startAnewIfElsewhere(UUID atlas, ResourceKey<Level> dimension, int layer) {
        if (!atlas.equals(mappedFor) || dimension != mappedDimension || layer != mappedLayer) {
            mappedFor = atlas;
            mappedDimension = dimension;
            mappedLayer = layer;
            mappedAt.clear();
        }
    }

    static long timeKey(int layer, int chunkX, int chunkZ) {
        // Chunk positions need 22 bits each, which leaves room for the layer.
        return (long) (layer + 1) << 44 | (chunkX & 0x3FFFFFL) << 22 | chunkZ & 0x3FFFFFL;
    }

    /** A chunk that is come back to counts as not mapped yet, which only means that it is looked at sooner. */
    static void forgetFarChunks(Long2LongOpenHashMap times, int centerX, int centerZ, int reach) {
        times.keySet().removeIf((LongPredicate) key -> {
            // The reverse of timeKey, with the sign of each 22 bits.
            int chunkX = (int) (key << 20 >> 42);
            int chunkZ = (int) (key << 42 >> 42);
            return Math.abs(chunkX - centerX) > reach || Math.abs(chunkZ - centerZ) > reach;
        });
    }

    /** The nearest chunk that hasn't been mapped yet, or else the one that is most overdue, where near ones count more. */
    private long nextChunk(ServerPlayer player, int layer, int radius, long now) {
        int centerX = player.chunkPosition().x();
        int centerZ = player.chunkPosition().z();
        long best = ChunkPos.INVALID_CHUNK_POS;
        double bestUrgency = 0;
        for (int dz = -radius; dz <= radius; dz++) {
            for (int dx = -radius; dx <= radius; dx++) {
                int distance = dx * dx + dz * dz;
                if (distance > radius * radius + 1) {
                    continue;
                }
                long time = mappedAt.getOrDefault(timeKey(layer, centerX + dx, centerZ + dz), Long.MIN_VALUE);
                double urgency;
                if (time == Long.MIN_VALUE) {
                    urgency = 1e9 - distance;
                } else {
                    urgency = now - time < REST_TICKS ? 0 : (now - time) / (distance + 4.0);
                }
                if (urgency > bestUrgency) {
                    bestUrgency = urgency;
                    best = ChunkPos.pack(centerX + dx, centerZ + dz);
                }
            }
        }
        return best;
    }

    private void map(Survey survey, ServerLevel level, int layer, int chunkX, int chunkZ) {
        // A chunk that isn't loaded yet gets a time as well, so that it doesn't hold up the others.
        mappedAt.put(timeKey(layer, chunkX, chunkZ), level.getGameTime());
        byte[] colors = Sampler.sample(level, layer, chunkX, chunkZ);
        if (colors != null) {
            survey.paintChunk(level.dimension(), layer, chunkX, chunkZ, colors);
        }
    }

    // Sending

    void watch(WatchPayload payload) {
        if (payload.fresh() || !payload.atlas().equals(watchedAtlas)) {
            forgetWhatWasSent();
        }
        watchedAtlas = payload.atlas();
        watchedSurvey = payload.survey();
        watched.clear();
        for (Watched tile : payload.tiles()) {
            TileKey key = new TileKey(payload.dimension(), payload.layer(), tile.scale(), tile.x(), tile.z());
            if (key.isValid()) {
                watched.put(key, tile);
            }
        }
    }

    private void forgetWhatWasSent() {
        marksSent.clear();
        marksRevisions = List.of();
        marksReset = true;
        mapsSentOf = null;
        holdersSent = false;
    }

    @Nullable UUID watchedAtlas() {
        return watchedAtlas;
    }

    void stopWatching() {
        watchedAtlas = null;
        watched.clear();
        lectern = null;
    }

    void sendUpdates(ServerPlayer player, ItemStack atlas) {
        // Right after a quill was put in or taken out, the client may still ask for the other survey.
        if (AtlasItem.shownId(atlas).equals(watchedSurvey)) {
            sendTiles(player);
        }
        sendMarks(player, atlas);
        if (lectern == null) {
            sendStoredMaps(player, atlas);
        }
    }

    private void sendTiles(ServerPlayer player) {
        Survey survey = Waybook.surveys().get(watchedSurvey);
        int bytes = 0;
        int files = 0;
        for (Map.Entry<TileKey, Watched> entry : watched.entrySet()) {
            TileKey key = entry.getKey();
            Watched known = entry.getValue();
            if (!survey.isLoaded(key) && files++ >= FILES_PER_TICK) {
                continue;
            }
            Tile tile = survey.tile(key);
            TilePayload payload = null;
            if (known.strips().isPresent()) {
                payload = differences(survey.id(), key, tile, known.strips().get());
            } else if (tile != null && tile.revision() > known.revision()) {
                payload = rows(survey.id(), key, tile, row -> tile.hasRowChangedSince(row, known.revision()));
            }
            if (payload != null) {
                ServerPlayNetworking.send(player, payload);
                entry.setValue(new Watched(key.scale(), key.x(), key.z(), payload.revision(), Optional.empty()));
                bytes += payload.colors().length;
                if (bytes >= BYTES_PER_TICK) {
                    return;
                }
            }
        }
    }

    /** What is different from what the client kept. If the world no longer knows the tile, all of it goes. */
    private static TilePayload differences(UUID survey, TileKey key, @Nullable Tile tile, List<Integer> strips) {
        Tile current = tile != null ? tile : Tile.blank();
        int[] hashes = Tile.stripHashes(current.colors());
        return rows(survey, key, current, row -> {
            int strip = row / Tile.STRIP_ROWS;
            return strip >= strips.size() || strips.get(strip) != hashes[strip];
        });
    }

    private static TilePayload rows(UUID survey, TileKey key, Tile tile, IntPredicate isIncluded) {
        long firstRows = 0;
        long lastRows = 0;
        byte[] colors = new byte[Tile.AREA];
        int length = 0;
        for (int row = 0; row < TileKey.SIZE; row++) {
            if (isIncluded.test(row)) {
                if (row < Long.SIZE) {
                    firstRows |= 1L << row;
                } else {
                    lastRows |= 1L << row - Long.SIZE;
                }
                tile.copyRow(row, colors, length);
                length += TileKey.SIZE;
            }
        }
        return new TilePayload(survey, key, tile.revision(), firstRows, lastRows, Arrays.copyOf(colors, length));
    }

    /** The atlas's own marks, the public ones of its group and everyone's banners. */
    private void sendMarks(ServerPlayer player, ItemStack atlas) {
        Survey own = AtlasStorage.own(atlas);
        Survey shown = AtlasStorage.shown(atlas);
        Banners banners = Waybook.surveys().banners();
        List<Integer> revisions = List.of(own.marksRevision(), shown.marksRevision(), banners.revision());
        if (!marksReset && revisions.equals(marksRevisions)) {
            return;
        }
        Map<UUID, Mark> marks = new LinkedHashMap<>();
        own.marks().forEach(mark -> marks.put(mark.id(), mark));
        if (shown != own) {
            shown.marks().stream().filter(Mark::isPublic).forEach(mark -> marks.put(mark.id(), mark));
        }
        banners.marks().forEach(mark -> marks.put(mark.id(), mark));

        List<UUID> removed = marksSent.keySet().stream().filter(id -> !marks.containsKey(id)).toList();
        List<Mark> added = marks.values().stream().filter(mark -> !mark.equals(marksSent.get(mark.id())))
                .limit(WaybookPayloads.MOST_PER_MESSAGE).toList();
        removed.forEach(marksSent::remove);
        added.forEach(mark -> marksSent.put(mark.id(), mark));
        ServerPlayNetworking.send(player, new MarksPayload(watchedAtlas, marksReset, removed, added));
        marksReset = false;
        if (added.size() < WaybookPayloads.MOST_PER_MESSAGE) {
            marksRevisions = revisions;
        }
    }

    private void sendStoredMaps(ServerPlayer player, ItemStack atlas) {
        StoredMaps stored = AtlasStorage.own(atlas).storedMaps();
        boolean reset = stored != mapsSentOf;
        if (reset) {
            mapsSentOf = stored;
            mapsSent.clear();
            lastMapSent = 0;
        }
        boolean isComplete = stored.maps().isEmpty() || stored.maps().lastKey() <= lastMapSent;
        if (!reset && isComplete && stored.version() == mapsVersion) {
            return;
        }
        mapsVersion = stored.version();
        List<Integer> removed = mapsSent.intStream().filter(number -> !stored.maps().containsKey(number)).boxed().toList();
        removed.forEach(number -> mapsSent.remove(number.intValue()));
        List<StoredMap> added = stored.maps().tailMap(lastMapSent, false).entrySet().stream().limit(WaybookPayloads.MOST_PER_MESSAGE)
                .map(entry -> describe(entry.getKey(), entry.getValue())).toList();
        for (StoredMap map : added) {
            mapsSent.add(map.number());
            lastMapSent = map.number();
        }
        ServerPlayNetworking.send(player, new StoredMapsPayload(watchedAtlas, reset, removed, added, stored.empty()));
    }

    private static StoredMap describe(int number, StoredMaps.Entry map) {
        return new StoredMap(number, map.id(), map.dimension(), map.scale(), map.centerX(), map.centerZ(), map.locked());
    }

    void sendHolders(ServerPlayer player, List<WaybookPayloads.Holder> holders) {
        if (!holders.isEmpty() || holdersSent) {
            holdersSent = !holders.isEmpty();
            ServerPlayNetworking.send(player, new HoldersPayload(holders));
        }
    }
}
