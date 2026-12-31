package com.thenathe.waybook.client.map;

import com.thenathe.waybook.item.AtlasItem;
import com.thenathe.waybook.item.WaybookItems;
import com.thenathe.waybook.mark.Mark;
import com.thenathe.waybook.network.WaybookPayloads;
import com.thenathe.waybook.network.WaybookPayloads.Holder;
import com.thenathe.waybook.network.WaybookPayloads.MarksPayload;
import com.thenathe.waybook.network.WaybookPayloads.StoredMap;
import com.thenathe.waybook.network.WaybookPayloads.StoredMapsPayload;
import com.thenathe.waybook.network.WaybookPayloads.TilePayload;
import com.thenathe.waybook.network.WaybookPayloads.WatchPayload;
import com.thenathe.waybook.network.WaybookPayloads.Watched;
import com.thenathe.waybook.survey.TileGroup;
import com.thenathe.waybook.survey.TileKey;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * What the client knows of the atlas that it shows. Drawing a tile asks for it, and once in a while the server is told which
 * tiles are being drawn, so that it sends those and their changes.
 */
public final class AtlasView {
    private static final int MOST_CACHED = 1024;
    private static final int ASK_INTERVAL_TICKS = 3;
    /** Asks again even if nothing has changed, in case the server stopped sending. */
    private static final int REPEAT_INTERVAL_TICKS = 100;
    private static final int SAVE_INTERVAL_TICKS = 100;
    /** How long to wait for a server to say which world it is. */
    private static final int WORLD_WAIT_TICKS = 40;

    private static final Map<TileKey, ClientTile> TILES = new LinkedHashMap<>(64, 0.75F, true);
    private static final Set<TileKey> WANTED = new HashSet<>();
    private static Set<TileKey> asked = Set.of();
    private static @Nullable TileKey lastWanted;
    private static int ticksSinceAsking;
    private static int ticksSinceSaving;
    private static int ticksWithoutWorld;
    private static @Nullable UUID world;

    private static @Nullable UUID atlas;
    /** The one that the atlas shows, which is that of its group if it has a quill. */
    private static @Nullable UUID survey;
    private static boolean fresh;
    private static TileCache cache = new TileCache(null);
    private static final Map<UUID, Mark> MARKS = new LinkedHashMap<>();
    private static List<Mark> marks = List.of();
    private static List<Holder> holders = List.of();
    private static final Map<Integer, StoredMap> STORED_MAPS = new TreeMap<>();
    private static List<StoredMap> storedMaps = List.of();
    private static int emptyMaps;

    private AtlasView() {
    }

    /** Everything after this is about the given atlas. */
    public static void show(UUID shownAtlas, UUID shownSurvey) {
        if (!shownAtlas.equals(atlas)) {
            clear();
            atlas = shownAtlas;
            fresh = true;
        }
        if (!shownSurvey.equals(survey)) {
            clearTiles();
            holders = List.of();
            survey = shownSurvey;
            cache = new TileCache(cacheFolder());
        }
    }

    public static void show(ItemStack shown) {
        show(shown.get(WaybookItems.ATLAS_ID), AtlasItem.shownId(shown));
    }

    /** In single-player the world has everything itself. */
    private static @Nullable Path cacheFolder() {
        Minecraft minecraft = Minecraft.getInstance();
        if (world == null || survey == null || minecraft.hasSingleplayerServer()) {
            return null;
        }
        return minecraft.gameDirectory.toPath().toAbsolutePath().normalize().resolve("waybook-cache").resolve(world.toString()).resolve(survey.toString());
    }

    private static void clearTiles() {
        cache.save();
        cache = new TileCache(null);
        TILES.values().forEach(ClientTile::close);
        TILES.clear();
        WANTED.clear();
        asked = Set.of();
        ticksSinceAsking = REPEAT_INTERVAL_TICKS;
        survey = null;
    }

    private static void clear() {
        clearTiles();
        atlas = null;
        MARKS.clear();
        marks = List.of();
        holders = List.of();
        STORED_MAPS.clear();
        storedMaps = List.of();
        emptyMaps = 0;
    }

    /** Also saves what is kept of the server's map. */
    public static void leaveWorld() {
        clear();
        world = null;
        ticksWithoutWorld = 0;
    }

    public static void enterWorld(UUID entered) {
        if (!entered.equals(world)) {
            clear();
            world = entered;
        }
    }

    static @Nullable ClientTile tile(TileKey key) {
        // Only one layer of one world is asked for at a time, the one that was drawn last.
        if (lastWanted != null && (lastWanted.dimension() != key.dimension() || lastWanted.layer() != key.layer())) {
            WANTED.clear();
        }
        lastWanted = key;
        if (WANTED.size() < WaybookPayloads.MOST_WATCHED) {
            WANTED.add(key);
        }
        ClientTile tile = TILES.get(key);
        if (tile == null && !isWaitingForWorld()) {
            TileGroup group = cache.groupOf(key);
            if (group != null && group.get(key.x(), key.z()) != null) {
                tile = open(key, group);
            }
        }
        return tile;
    }

    private static ClientTile open(TileKey key, TileGroup group) {
        return TILES.computeIfAbsent(key, unused -> new ClientTile(group.getOrCreate(key.x(), key.z()).colors()));
    }

    public static List<Mark> marks() {
        return marks;
    }

    public static List<Holder> holders() {
        return holders;
    }

    public static List<StoredMap> storedMaps() {
        return storedMaps;
    }

    public static int emptyMaps() {
        return emptyMaps;
    }

    private static boolean isWaitingForWorld() {
        return world == null && ticksWithoutWorld < WORLD_WAIT_TICKS && !Minecraft.getInstance().hasSingleplayerServer();
    }

    public static void tick() {
        // The game doesn't always say so when the player leaves a server.
        if (Minecraft.getInstance().getConnection() == null) {
            if (atlas != null || world != null) {
                leaveWorld();
            }
            return;
        }
        if (atlas == null) {
            return;
        }
        if (isWaitingForWorld()) {
            ticksWithoutWorld++;
            return;
        }
        ticksSinceAsking++;
        ask();
        if (++ticksSinceSaving >= SAVE_INTERVAL_TICKS) {
            ticksSinceSaving = 0;
            cache.save();
            Set<TileKey> used = new HashSet<>(asked);
            used.addAll(TILES.keySet());
            cache.forgetUnused(used);
        }
    }

    private static void ask() {
        boolean isDue = ticksSinceAsking >= ASK_INTERVAL_TICKS && !WANTED.equals(asked) || ticksSinceAsking >= REPEAT_INTERVAL_TICKS;
        if (!isDue || WANTED.isEmpty() || !ClientPlayNetworking.canSend(WatchPayload.TYPE)) {
            return;
        }
        // The files are read in a moment, and then the server needn't send what is in them.
        if (WANTED.stream().anyMatch(key -> cache.groupOf(key) == null)) {
            return;
        }
        asked = Set.copyOf(WANTED);
        WANTED.clear();
        ticksSinceAsking = 0;
        List<Watched> tiles = new ArrayList<>();
        int withStrips = 0;
        for (TileKey key : asked) {
            ClientTile tile = TILES.get(key);
            boolean wasKept = tile != null && tile.revision() == 0 && !tile.isBlank() && withStrips < WatchPayload.MOST_WITH_STRIPS;
            withStrips += wasKept ? 1 : 0;
            tiles.add(new Watched(key.scale(), key.x(), key.z(), tile == null ? 0 : tile.revision(),
                    wasKept ? Optional.of(tile.stripHashes()) : Optional.empty()));
        }
        ClientPlayNetworking.send(new WatchPayload(atlas, survey, fresh, lastWanted.dimension(), lastWanted.layer(), tiles));
        fresh = false;
    }

    public static void receive(TilePayload payload) {
        if (!payload.survey().equals(survey)) {
            return;
        }
        TileGroup group = cache.groupOf(payload.tile());
        if (group == null) {
            return;
        }
        open(payload.tile(), group).receive(payload);
        group.dirty |= payload.colors().length > 0;
        Iterator<Map.Entry<TileKey, ClientTile>> oldest = TILES.entrySet().iterator();
        while (TILES.size() > MOST_CACHED && oldest.hasNext()) {
            Map.Entry<TileKey, ClientTile> entry = oldest.next();
            if (!asked.contains(entry.getKey())) {
                entry.getValue().close();
                oldest.remove();
            }
        }
    }

    public static void receive(MarksPayload payload) {
        if (!payload.atlas().equals(atlas)) {
            return;
        }
        if (payload.reset()) {
            MARKS.clear();
        }
        payload.removed().forEach(MARKS::remove);
        payload.added().forEach(mark -> MARKS.put(mark.id(), mark));
        marks = List.copyOf(MARKS.values());
    }

    public static void receiveHolders(List<Holder> received) {
        holders = received;
    }

    public static void receive(StoredMapsPayload payload) {
        if (!payload.atlas().equals(atlas)) {
            return;
        }
        if (payload.reset()) {
            STORED_MAPS.clear();
        }
        payload.removed().forEach(STORED_MAPS::remove);
        payload.added().forEach(map -> STORED_MAPS.put(map.number(), map));
        storedMaps = List.copyOf(STORED_MAPS.values());
        emptyMaps = payload.empty();
    }
}
