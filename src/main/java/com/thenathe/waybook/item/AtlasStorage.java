package com.thenathe.waybook.item;

import com.thenathe.waybook.Waybook;
import com.thenathe.waybook.survey.MapImport;
import com.thenathe.waybook.survey.StoredMaps;
import com.thenathe.waybook.survey.Survey;
import com.thenathe.waybook.survey.SurveyStore;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** The server's side of an atlas: the surveys behind it and the maps in it. */
public final class AtlasStorage {
    private AtlasStorage() {
    }

    /** Gives a new atlas its survey, and carries out what was crafted or put into it since the last time. */
    public static void settle(ItemStack atlas, ServerLevel level) {
        SurveyStore surveys = Waybook.surveys();
        UUID id = atlas.get(WaybookItems.ATLAS_ID);
        if (id == null) {
            id = UUID.randomUUID();
            atlas.set(WaybookItems.ATLAS_ID, id);
        }
        UUID own = id;
        List<UUID> originals = atlas.remove(WaybookItems.COPY_OF);
        if (originals != null) {
            originals.forEach(original -> surveys.copy(own, original));
        }
        List<UUID> toAbsorb = atlas.remove(WaybookItems.TO_ABSORB);
        if (toAbsorb != null) {
            toAbsorb.stream().distinct().forEach(other -> surveys.combine(own, other));
        }
        joinGroup(atlas, own, level.getGameTime());
        AtlasMaps arrived = atlas.getOrDefault(WaybookItems.MAPS, AtlasMaps.EMPTY);
        if (!arrived.maps().isEmpty()) {
            atlas.set(WaybookItems.MAPS, AtlasMaps.EMPTY);
            arrived.maps().forEach(map -> store(atlas, map.create(), level));
        }
        updateCount(atlas);
    }

    private static void joinGroup(ItemStack atlas, UUID own, long now) {
        UUID group = Sharing.of(atlas).group();
        UUID joined = atlas.get(WaybookItems.JOINED);
        if (group == null ? joined == null : group.equals(joined)) {
            return;
        }
        if (joined != null) {
            Waybook.surveys().leave(own, joined);
        }
        if (group != null) {
            Waybook.surveys().join(own, group);
            atlas.set(WaybookItems.JOINED, group);
        } else {
            atlas.remove(WaybookItems.JOINED);
        }
        atlas.set(WaybookItems.QUILL_MOVED, now);
    }

    /** What belongs to this atlas alone: its private marks and the maps in it. */
    public static Survey own(ItemStack atlas) {
        return Waybook.surveys().get(atlas.get(WaybookItems.ATLAS_ID));
    }

    /** The survey that the atlas shows and writes in, which is that of its group if it has a quill. */
    public static Survey shown(ItemStack atlas) {
        return Waybook.surveys().get(AtlasItem.shownId(atlas));
    }

    /** All that are in the given stack. The atlas must have room and have been settled. */
    static void store(ItemStack atlas, ItemStack maps, ServerLevel level) {
        StoredMaps stored = own(atlas).storedMaps();
        if (maps.is(Items.MAP)) {
            stored.addEmpty(maps.getCount());
            return;
        }
        ItemStackTemplate map = ItemStackTemplate.fromNonEmptyStack(maps, 1);
        for (int count = 0; count < maps.getCount(); count++) {
            stored.add(MapImport.describe(map, level));
        }
        MapImport.importMarks(own(atlas), map, level);
        MapImport.importLand(own(atlas), map, level);
        if (shown(atlas) != own(atlas)) {
            MapImport.importLand(shown(atlas), map, level);
        }
    }

    static void updateCount(ItemStack atlas) {
        StoredMaps stored = own(atlas).storedMaps();
        AtlasMaps.Count count = new AtlasMaps.Count(stored.maps().size(), stored.empty());
        if (!count.equals(atlas.getOrDefault(WaybookItems.STORED, AtlasMaps.Count.NONE))) {
            atlas.set(WaybookItems.STORED, count);
        }
    }

    /** @param number of the map, or null for as many empty ones as fit in a slot */
    public static ItemStack takeOut(ItemStack atlas, @Nullable Integer number) {
        StoredMaps stored = own(atlas).storedMaps();
        ItemStack taken;
        if (number == null) {
            int empty = stored.takeEmpty(new ItemStack(Items.MAP).getMaxStackSize());
            taken = empty == 0 ? ItemStack.EMPTY : new ItemStack(Items.MAP, empty);
        } else {
            StoredMaps.Entry map = stored.take(number);
            taken = map == null ? ItemStack.EMPTY : map.item().create();
        }
        updateCount(atlas);
        return taken;
    }

    /** The map that was put in last, or empty ones if there are no others. */
    static ItemStack takeLast(ItemStack atlas) {
        StoredMaps stored = own(atlas).storedMaps();
        return takeOut(atlas, stored.maps().isEmpty() ? null : stored.maps().lastKey());
    }
}
