package com.thenathe.waybook.survey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.waybook.mark.Mark;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SurveyTest {
    private static final byte GRASS = 6;
    private static final byte SAND = 10;
    private static final UUID FIRST = new UUID(0, 1);
    private static final UUID SECOND = new UUID(0, 2);
    private static final UUID GROUP = new UUID(0, 3);

    @TempDir
    private Path folder;
    private long now = 1;
    private int worldSeconds = 1000;
    private final Map<MapId, MapItemSavedData> maps = new HashMap<>();

    @BeforeAll
    static void loadGame() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private SurveyStore open() {
        return new SurveyStore(folder, () -> now, () -> worldSeconds, maps::get, NbtOps.INSTANCE);
    }

    private static void finishMerging(SurveyStore store) {
        while (store.isMerging()) {
            store.tick();
        }
    }

    private static Mark pin(String name, boolean isPublic) {
        return new Mark(UUID.randomUUID(), Mark.Kind.PIN, Level.OVERWORLD, 1, 64, 1, Mark.PIN_ICON, 0, name, isPublic, FIRST);
    }

    private static StoredMaps.Entry map(int id) {
        ItemStackTemplate item = new ItemStackTemplate(Items.FILLED_MAP, DataComponentPatch.builder().set(DataComponents.MAP_ID, new MapId(id)).build());
        return new StoredMaps.Entry(item, Level.OVERWORLD, 1, 64, 64, false);
    }

    private static byte[] chunkOf(byte color) {
        byte[] colors = new byte[256];
        Arrays.fill(colors, color);
        return colors;
    }

    private static byte colorAt(Survey survey, int scale, int blockX, int blockZ) {
        Tile tile = survey.tile(TileKey.at(Level.OVERWORLD, Layers.SURFACE, scale, blockX, blockZ));
        return tile == null ? 0 : tile.get(Math.floorMod(TileKey.pixel(blockX, scale), 128), Math.floorMod(TileKey.pixel(blockZ, scale), 128));
    }

    @Test
    void aChunkShowsAtEveryScale() {
        try (SurveyStore store = open()) {
            Survey survey = store.get(FIRST);
            for (int[] chunk : new int[][] {{0, 0}, {-5, 3}, {-1000, 777}, {3, 4}}) {
                survey.paintChunk(Level.OVERWORLD, Layers.SURFACE, chunk[0], chunk[1], chunkOf(GRASS));
                for (int scale = 0; scale <= TileKey.COARSEST_SCALE; scale++) {
                    assertEquals(GRASS, colorAt(survey, scale, chunk[0] * 16 + 7, chunk[1] * 16 + 9));
                    assertEquals(0, colorAt(survey, scale, chunk[0] * 16 + 16, chunk[1] * 16 + 16 + (1 << scale)));
                }
            }
        }
    }

    @Test
    void everythingComesBackAfterARestart() {
        Mark mark = new Mark(UUID.randomUUID(), Mark.Kind.PIN, Level.NETHER, 5, 60, -7, Mark.PIN_ICON, 0x123456, "Fortress \"é\"");
        try (SurveyStore store = open()) {
            store.get(FIRST).paintChunk(Level.OVERWORLD, Layers.SURFACE, 40, -40, chunkOf(SAND));
            store.get(FIRST).paintChunk(Level.NETHER, 3, 1, 1, chunkOf(GRASS));
            store.get(FIRST).putMark(mark);
        }
        try (SurveyStore store = open()) {
            Survey survey = store.get(FIRST);
            assertEquals(SAND, colorAt(survey, 0, 40 * 16, -40 * 16));
            assertEquals(SAND, colorAt(survey, 4, 40 * 16, -40 * 16));
            assertNotNull(survey.tile(TileKey.at(Level.NETHER, 3, 0, 16, 16)));
            assertEquals(List.of(mark), List.copyOf(survey.marks()));
        }
    }

    @Test
    void whatWasForgottenIsReadAgain() {
        try (SurveyStore store = open()) {
            Survey survey = store.get(FIRST);
            survey.paintChunk(Level.OVERWORLD, Layers.SURFACE, 0, 0, chunkOf(GRASS));
            TileKey key = TileKey.at(Level.OVERWORLD, Layers.SURFACE, 0, 0, 0);
            int revision = survey.tile(key).revision();
            for (now = 0; now < 5000; now += 100) {
                store.tick();
            }
            assertFalse(survey.isLoaded(key));
            assertEquals(GRASS, colorAt(store.get(FIRST), 0, 3, 3));
            assertTrue(store.get(FIRST).tile(key).revision() > revision, "players must be sent it again");
        }
    }

    @Test
    void atlasesKnowNothingOfEachOtherUntilTheyAreCombined() {
        try (SurveyStore store = open()) {
            store.get(FIRST).paintChunk(Level.OVERWORLD, Layers.SURFACE, 0, 0, chunkOf(GRASS));
            store.get(SECOND).paintChunk(Level.OVERWORLD, Layers.SURFACE, 0, 0, chunkOf(SAND));
            store.get(SECOND).paintChunk(Level.OVERWORLD, Layers.SURFACE, 200, 200, chunkOf(SAND));
            assertNull(store.get(FIRST).tile(TileKey.at(Level.OVERWORLD, Layers.SURFACE, 0, 3200, 3200)));
            store.combine(FIRST, SECOND);
            finishMerging(store);
            assertEquals(GRASS, colorAt(store.get(FIRST), 0, 0, 0), "what was seen at the same time stays");
            assertEquals(SAND, colorAt(store.get(FIRST), 0, 3200, 3200));
            assertEquals(SAND, colorAt(store.get(FIRST), 4, 3200, 3200));
        }
    }

    @Test
    void linkedMapsFollowAndOthersDoNot() {
        MapItemSavedData linked = MapItemSavedData.createFresh(0, 0, (byte) 1, true, false, Level.OVERWORLD);
        MapItemSavedData other = MapItemSavedData.createFresh(0, 0, (byte) 1, true, false, Level.OVERWORLD);
        maps.put(new MapId(1), linked);
        maps.put(new MapId(2), other);
        try (SurveyStore store = open()) {
            store.get(FIRST).link(TileKey.at(Level.OVERWORLD, Layers.SURFACE, 1, 0, 0), new MapId(1));
            store.get(FIRST).paintChunk(Level.OVERWORLD, Layers.SURFACE, 0, 0, chunkOf(GRASS));
        }
        int pixel = TileKey.pixel(0, 1);
        assertEquals(GRASS, linked.colors[pixel + pixel * 128]);
        assertEquals(0, other.colors[pixel + pixel * 128]);
    }

    @Test
    void aMapOnlyFillsWhatIsNotKnownYet() {
        byte[] map = new byte[Tile.AREA];
        Arrays.fill(map, SAND);
        try (SurveyStore store = open()) {
            Survey survey = store.get(FIRST);
            survey.paintChunk(Level.OVERWORLD, Layers.SURFACE, 0, 0, chunkOf(GRASS));
            survey.fillFrom(TileKey.at(Level.OVERWORLD, Layers.SURFACE, 2, 0, 0), map);
            assertEquals(GRASS, colorAt(survey, 2, 0, 0));
            assertEquals(SAND, colorAt(survey, 2, 100, 100));
            assertEquals(SAND, colorAt(survey, 4, 100, 100));
            assertEquals(0, colorAt(survey, 1, 100, 100), "a coarse map says nothing about finer scales");
        }
    }

    @Test
    void theNameOfADimensionCannotLeadOutOfTheAtlas() throws IOException {
        try (SurveyStore store = open()) {
            store.get(SECOND).paintChunk(Level.OVERWORLD, Layers.SURFACE, 0, 0, chunkOf(GRASS));
        }
        Path notAMap = folder.resolve("elsewhere/surface/scale0/0.0.tiles");
        Files.createDirectories(notAMap.getParent());
        Files.writeString(notAMap, "somebody else's file");
        try (SurveyStore store = open()) {
            Survey survey = store.get(FIRST);
            ResourceKey<Level> othersAtlas = ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace("../../" + SECOND + "/minecraft/overworld"));
            ResourceKey<Level> elsewhere = ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace("../../elsewhere"));
            assertNull(survey.tile(new TileKey(othersAtlas, Layers.SURFACE, 0, 0, 0)));
            assertNull(survey.tile(new TileKey(elsewhere, Layers.SURFACE, 0, 0, 0)));
            assertEquals(GRASS, colorAt(store.get(SECOND), 0, 3, 3));
        }
        assertEquals("somebody else's file", Files.readString(notAMap));
    }

    @Test
    void anUnreadableFileIsKept() throws IOException {
        try (SurveyStore store = open()) {
            store.get(FIRST).paintChunk(Level.OVERWORLD, Layers.SURFACE, 0, 0, chunkOf(GRASS));
        }
        Path file;
        try (Stream<Path> files = Files.walk(folder)) {
            file = files.filter(path -> path.toString().contains("scale0") && path.toString().endsWith(".tiles")).findFirst().orElseThrow();
        }
        Files.writeString(file, "broken");
        try (SurveyStore store = open()) {
            store.get(FIRST).paintChunk(Level.OVERWORLD, Layers.SURFACE, 1, 1, chunkOf(SAND));
        }
        try (Stream<Path> files = Files.list(file.getParent())) {
            assertTrue(files.anyMatch(path -> path.toString().contains("unreadable")));
        }
    }

    @Test
    void whatWasSeenLastWinsWhenAnAtlasJoinsAndLeavesAGroup() {
        try (SurveyStore store = open()) {
            store.get(GROUP).paintChunk(Level.OVERWORLD, Layers.SURFACE, 0, 0, chunkOf(GRASS));
            store.get(FIRST).paintChunk(Level.OVERWORLD, Layers.SURFACE, 5, 0, chunkOf(GRASS));
            worldSeconds += 10;
            store.get(FIRST).paintChunk(Level.OVERWORLD, Layers.SURFACE, 0, 0, chunkOf(SAND));
            store.get(GROUP).paintChunk(Level.OVERWORLD, Layers.SURFACE, 5, 0, chunkOf(SAND));
            store.join(FIRST, GROUP);
            finishMerging(store);
            assertEquals(SAND, colorAt(store.get(GROUP), 0, 0, 0));
            assertEquals(SAND, colorAt(store.get(GROUP), 3, 0, 0), "coarser scales follow");
            assertEquals(SAND, colorAt(store.get(GROUP), 0, 80, 0), "the group's was newer");
            assertEquals(GRASS, colorAt(store.get(FIRST), 0, 80, 0), "the atlas gets the rest when it leaves");

            worldSeconds += 10;
            store.get(GROUP).paintChunk(Level.OVERWORLD, Layers.SURFACE, -200, 7, chunkOf(GRASS));
            store.leave(FIRST, GROUP);
            finishMerging(store);
            assertEquals(SAND, colorAt(store.get(FIRST), 0, 80, 0));
            assertEquals(GRASS, colorAt(store.get(FIRST), 0, -3200, 112));
        }
    }

    @Test
    void onlyPublicMarksAreShared() {
        Mark secret = pin("Secret", false);
        Mark shared = pin("Shared", true);
        Mark theirs = pin("Theirs", true);
        try (SurveyStore store = open()) {
            store.get(FIRST).putMark(secret);
            store.get(FIRST).putMark(shared);
            store.get(GROUP).putMark(theirs);
            store.join(FIRST, GROUP);
            finishMerging(store);
            assertEquals(Set.of(theirs, shared), Set.copyOf(store.get(GROUP).marks()));
            assertEquals(List.of(secret), List.copyOf(store.get(FIRST).marks()));
            store.get(GROUP).removeMark(shared.id());
            store.leave(FIRST, GROUP);
            finishMerging(store);
            assertEquals(Set.of(secret, theirs), Set.copyOf(store.get(FIRST).marks()), "what the group deleted is gone");
        }
    }

    @Test
    void aMergeThatWasCutShortIsFinishedAfterARestart() {
        try (SurveyStore store = open()) {
            for (int chunk = 0; chunk < 300; chunk += 20) {
                store.get(FIRST).paintChunk(Level.OVERWORLD, Layers.SURFACE, chunk, 0, chunkOf(GRASS));
            }
            store.join(FIRST, GROUP);
            store.tick();
            assertTrue(store.isMerging());
        }
        try (SurveyStore store = open()) {
            finishMerging(store);
            for (int chunk = 0; chunk < 300; chunk += 20) {
                assertEquals(GRASS, colorAt(store.get(GROUP), 0, chunk * 16, 0));
            }
        }
        try (SurveyStore store = open()) {
            assertFalse(store.isMerging());
        }
    }

    @Test
    void mapsStayInTheAtlasAndMoveWithIt() {
        try (SurveyStore store = open()) {
            StoredMaps maps = store.get(SECOND).storedMaps();
            for (int id = 1; id <= 20; id++) {
                maps.add(map(id));
            }
            maps.addEmpty(70);
            assertEquals(map(3), maps.take(3));
        }
        try (SurveyStore store = open()) {
            assertEquals(19, store.get(SECOND).storedMaps().maps().size());
            store.combine(FIRST, SECOND);
            StoredMaps maps = store.get(FIRST).storedMaps();
            assertEquals(19 + 70, maps.count());
            assertEquals(0, store.get(SECOND).storedMaps().count());
            assertEquals(64, maps.takeEmpty(64));
            assertEquals(6, maps.takeEmpty(64));
            assertEquals(map(20), maps.maps().lastEntry().getValue());
        }
    }

    @Test
    void anAtlasRemembersWhatItPrinted() {
        TileKey tile = TileKey.at(Level.OVERWORLD, Layers.SURFACE, 2, 0, 0);
        try (SurveyStore store = open()) {
            store.get(FIRST).rememberPrint(tile, new MapId(7));
        }
        try (SurveyStore store = open()) {
            assertEquals(new MapId(7), store.get(FIRST).printOf(tile));
            assertNull(store.get(FIRST).printOf(tile.coarser()));
        }
    }

    /** As they were written before chunks had times. */
    @Test
    void filesOfTheFirstVersionCanBeRead() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            out.writeInt(0x57425447);
            out.writeByte(1);
            out.writeShort(0b11);
            byte[] colors = new byte[Tile.AREA];
            Arrays.fill(colors, GRASS);
            out.write(colors);
            Arrays.fill(colors, SAND);
            out.write(colors);
        }
        Path file = TileGroup.fileIn(folder.resolve(FIRST.toString()), new TileKey(Level.OVERWORLD, Layers.SURFACE, 0, 0, 0));
        Files.createDirectories(file.getParent());
        Files.write(file, bytes.toByteArray());
        try (SurveyStore store = open()) {
            assertEquals(GRASS, colorAt(store.get(FIRST), 0, 0, 0));
            assertEquals(SAND, colorAt(store.get(FIRST), 0, 100, 0));
        }
    }

    @Test
    void theHashOfAStripTellsWhetherItIsDifferent() {
        byte[] colors = new byte[Tile.AREA];
        int[] before = Tile.stripHashes(colors);
        colors[5 + 17 * TileKey.SIZE] = GRASS;
        int[] after = Tile.stripHashes(colors);
        for (int strip = 0; strip < Tile.STRIPS; strip++) {
            assertEquals(strip != 17 / Tile.STRIP_ROWS, before[strip] == after[strip]);
        }
    }
}
