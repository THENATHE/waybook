package com.thenathe.waybook.survey;

import com.thenathe.waybook.Waybook;
import com.thenathe.waybook.mark.Banners;
import com.thenathe.waybook.mark.Mark;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.MapDecorations;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.jspecify.annotations.Nullable;

/** Takes over what a map shows whenever it is put in an atlas, and keeps the map up to date from then on. */
public final class MapImport {
    private static final String CAVE_NOTE = "waybook_cave";

    private MapImport() {
    }

    /** What is noted of a map for the list of maps. One that the world has lost is kept all the same. */
    public static StoredMaps.Entry describe(ItemStackTemplate map, ServerLevel level) {
        MapItemSavedData data = dataOf(map, level);
        return data == null ? new StoredMaps.Entry(map, Level.OVERWORLD, 0, 0, 0, true)
                : new StoredMaps.Entry(map, data.dimension, data.scale, data.centerX, data.centerZ, data.locked);
    }

    private static @Nullable MapItemSavedData dataOf(ItemStackTemplate map, ServerLevel level) {
        MapId id = map.get(DataComponents.MAP_ID);
        return id == null ? null : level.getMapData(id);
    }

    public static void importMarks(Survey survey, ItemStackTemplate map, ServerLevel level) {
        MapItemSavedData data = dataOf(map, level);
        if (data == null) {
            return;
        }
        data.getBanners().forEach(banner -> Waybook.surveys().banners().put(Banners.markOf(data.dimension, banner)));
        map.getOrDefault(DataComponents.MAP_DECORATIONS, MapDecorations.EMPTY).decorations().forEach((key, decoration) -> {
            Mark mark = markOf(data, decoration);
            if (survey.mark(mark.id()) == null) {
                survey.putMark(mark);
            }
        });
    }

    public static void importLand(Survey survey, ItemStackTemplate map, ServerLevel level) {
        MapItemSavedData data = dataOf(map, level);
        if (data == null || showsCaves(map)) {
            return;
        }
        // A map of a world with a ceiling shows only noise. One that isn't on vanilla's grid can't be lined up.
        ServerLevel shown = level.getServer().getLevel(data.dimension);
        TileKey tile = TileKey.at(data.dimension, Layers.SURFACE, data.scale, data.centerX, data.centerZ);
        boolean onGrid = tile.centerX() == data.centerX && tile.centerZ() == data.centerZ;
        if (onGrid && shown != null && !shown.dimensionType().hasCeiling()) {
            survey.fillFrom(tile, data.colors);
            if (!data.locked) {
                MapId id = map.get(DataComponents.MAP_ID);
                survey.link(tile, id);
                survey.refreshMap(tile, id);
                if (survey.printOf(tile) == null) {
                    survey.rememberPrint(tile, id);
                }
            }
        }
    }

    /** Nothing else tells a printed map of a cave from one of the land above. Without the mod, custom data does no harm. */
    public static CustomData caveNote() {
        CompoundTag note = new CompoundTag();
        note.putBoolean(CAVE_NOTE, true);
        return CustomData.of(note);
    }

    private static boolean showsCaves(ItemStackTemplate map) {
        CustomData data = map.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().contains(CAVE_NOTE);
    }

    private static Mark markOf(MapItemSavedData data, MapDecorations.Entry decoration) {
        int x = (int) Math.floor(decoration.x());
        int z = (int) Math.floor(decoration.z());
        String icon = decoration.type().value().assetId().toString();
        UUID id = UUID.nameUUIDFromBytes((icon + " " + data.dimension.identifier() + " " + x + " " + z).getBytes(StandardCharsets.UTF_8));
        return new Mark(id, Mark.Kind.FROM_MAP, data.dimension, x, seaLevel(data), z, decoration.type().value().assetId(), 0xFFFFFF, "");
    }

    /** Maps don't say how high their marks are. */
    private static int seaLevel(MapItemSavedData data) {
        return data.dimension == Level.OVERWORLD ? 64 : 0;
    }
}
