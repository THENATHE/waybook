package com.thenathe.waybook.item;

import com.thenathe.waybook.Waybook;
import com.thenathe.waybook.WaybookConfig;
import com.thenathe.waybook.mark.Mark;
import com.thenathe.waybook.survey.Layers;
import com.thenathe.waybook.survey.MapImport;
import com.thenathe.waybook.survey.StoredMaps;
import com.thenathe.waybook.survey.Survey;
import com.thenathe.waybook.survey.TileKey;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.jspecify.annotations.Nullable;

/** Makes ordinary maps from an atlas. They hang in frames, can be copied and work without the mod. */
public final class MapPrinter {
    /** On a side. */
    public static final int MOST_TILES = 16;

    private MapPrinter() {
    }

    public static void print(ServerPlayer player, ItemStack atlas, TileKey first, int columns, int rows, boolean finished) {
        ServerLevel shown = player.level().getServer().getLevel(first.dimension());
        if (shown == null || !first.isValid() || columns < 1 || rows < 1 || columns > MOST_TILES || rows > MOST_TILES) {
            return;
        }
        int count = columns * rows;
        // At a lectern, the empty maps in the atlas are somebody else's.
        boolean holdsAtlas = AtlasItem.find(player, atlas.get(WaybookItems.ATLAS_ID)) == atlas;
        StoredMaps stored = holdsAtlas ? AtlasStorage.own(atlas).storedMaps() : null;
        if (WaybookConfig.get().printsCostMaps && !player.hasInfiniteMaterials() && !takeEmptyMaps(player.getInventory(), stored, count)) {
            player.sendOverlayMessage(Component.translatable("waybook.print.too_few_maps", count));
            return;
        }
        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                TileKey tile = new TileKey(first.dimension(), first.layer(), first.scale(), first.x() + column, first.z() + row);
                player.getInventory().placeItemBackInInventory(printTile(shown, atlas, tile, finished), Prediction.SERVER_ONLY);
            }
        }
        player.playSound(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT);
    }

    /** Printing the same place again gives a copy of the same map, unless it is a finished one. */
    private static ItemStack printTile(ServerLevel shown, ItemStack atlas, TileKey tile, boolean finished) {
        Survey own = AtlasStorage.own(atlas);
        Survey survey = AtlasStorage.shown(atlas);
        MapId known = finished ? null : knownPrint(shown, own, survey, tile);
        MapId id = known != null ? known : createMap(shown, survey, tile, finished);
        if (!finished) {
            for (Survey followed : List.of(own, survey)) {
                followed.link(tile, id);
                if (followed.printOf(tile) == null) {
                    followed.rememberPrint(tile, id);
                }
            }
            survey.refreshMap(tile, id);
        }

        ItemStack map = new ItemStack(Items.FILLED_MAP);
        map.set(DataComponents.MAP_ID, id);
        map.set(DataComponents.LORE, new ItemLore(List.of(
                Component.translatable("item.waybook.printed_map.place", tile.centerX(), tile.centerZ()).withStyle(ChatFormatting.GRAY),
                Component.translatable("item.waybook.printed_map.scale", 1 << tile.scale()).withStyle(ChatFormatting.GRAY))));
        if (tile.layer() != Layers.SURFACE) {
            map.set(DataComponents.CUSTOM_DATA, MapImport.caveNote());
        }
        own.marks().stream().filter(mark -> mark.kind() == Mark.Kind.FROM_MAP && isOn(tile, mark)).forEach(mark ->
                BuiltInRegistries.MAP_DECORATION_TYPE.listElements().filter(type -> type.value().assetId().equals(mark.icon())).findFirst().ifPresent(type ->
                        MapItemSavedData.addTargetDecoration(map, new BlockPos(mark.x(), mark.y(), mark.z()), mark.id().toString(), type)));
        return map;
    }

    private static @Nullable MapId knownPrint(ServerLevel shown, Survey own, Survey survey, TileKey tile) {
        for (Survey asked : List.of(own, survey)) {
            MapId known = asked.printOf(tile);
            if (known != null && shown.getMapData(known) != null) {
                return known;
            }
        }
        return null;
    }

    private static MapId createMap(ServerLevel shown, Survey survey, TileKey tile, boolean finished) {
        MapItemSavedData data = MapItemSavedData.createFresh(tile.centerX(), tile.centerZ(), (byte) tile.scale(), true, false, tile.dimension());
        // Held in the hand, a map of a cave would be drawn over by vanilla's own mapping. Locking it stops only that.
        if (finished || tile.layer() != Layers.SURFACE) {
            data = data.locked();
        }
        MapId id = shown.getFreeMapId();
        shown.setMapData(id, data);
        survey.refreshMap(tile, id);
        addBanners(shown, tile, data);
        return id;
    }

    /** Banners that still stand go on the map as if they had been marked with it. */
    private static void addBanners(ServerLevel shown, TileKey tile, MapItemSavedData data) {
        for (Mark mark : Waybook.surveys().banners().marks()) {
            if (isOn(tile, mark) && shown.isLoaded(new BlockPos(mark.x(), mark.y(), mark.z()))) {
                data.toggleBanner(shown, new BlockPos(mark.x(), mark.y(), mark.z()));
            }
        }
    }

    private static boolean isOn(TileKey tile, Mark mark) {
        return mark.dimension() == tile.dimension() && TileKey.tile(mark.x(), tile.scale()) == tile.x()
                && TileKey.tile(mark.z(), tile.scale()) == tile.z();
    }

    /** Those in the atlas go first. */
    private static boolean takeEmptyMaps(Inventory inventory, @Nullable StoredMaps stored, int count) {
        int found = stored != null ? stored.empty() : 0;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            found += inventory.getItem(slot).is(Items.MAP) ? inventory.getItem(slot).getCount() : 0;
        }
        if (found < count) {
            return false;
        }
        int left = stored != null ? count - stored.takeEmpty(count) : count;
        for (int slot = 0; slot < inventory.getContainerSize() && left > 0; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.is(Items.MAP)) {
                int taken = Math.min(left, stack.getCount());
                stack.shrink(taken);
                left -= taken;
            }
        }
        inventory.setChanged();
        return true;
    }
}
