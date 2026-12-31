package com.thenathe.waybook.client;

import com.thenathe.waybook.WaybookConfig;
import com.thenathe.waybook.client.hud.MinimapCorner;
import com.thenathe.waybook.client.hud.MinimapWhen;
import com.thenathe.waybook.client.settings.KitSettingsScreen;
import com.thenathe.waybook.client.settings.RowRules;
import com.thenathe.waybook.client.settings.RowText;
import com.thenathe.waybook.client.settings.SettingRow;
import com.thenathe.waybook.client.settings.SettingsPage;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** The settings screen: how this player sees the map, and how the world makes it. */
public final class WaybookSettings {
    private WaybookSettings() {
    }

    public static Screen create(@Nullable Screen parent) {
        ClientSettings settings = ClientSettings.get();
        return new KitSettingsScreen(Component.translatable("waybook.settings.title"), parent,
                List.of(minimapPage(settings), mapPage(settings), worldPage(WaybookConfig.get()), helpPage()), settings, WaybookSettings::save);
    }

    private static void save() {
        ClientSettings.get().save();
        if (mayChangeWorld()) {
            WaybookConfig.get().save();
        }
    }

    /** On a server its own file counts, not the one here. */
    private static boolean mayChangeWorld() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.getConnection() == null || minecraft.hasSingleplayerServer();
    }

    private static SettingsPage page(String name) {
        return new SettingsPage(Component.translatable("waybook.settings.page." + name));
    }

    private static SettingsPage minimapPage(ClientSettings settings) {
        ClientSettings defaults = new ClientSettings();
        return page("minimap")
                .add(flag("minimap", RowRules.FREE, defaults.minimap, () -> settings.minimap, value -> settings.minimap = value))
                .add(choice("minimap_when", MinimapWhen.class, settings::minimapWhen, settings::setMinimapWhen))
                .add(choice("minimap_corner", MinimapCorner.class, settings::minimapCorner, settings::setMinimapCorner))
                .add(SettingRow.slider(RowText.of("minimap_size"), RowRules.FREE, defaults.minimapSize(), ClientSettings.SMALLEST_MINIMAP, ClientSettings.LARGEST_MINIMAP,
                        value -> Component.translatable("waybook.settings.value.pixels", value), settings::minimapSize, settings::setMinimapSize))
                .add(flag("minimap_turns", RowRules.FREE, defaults.minimapTurns, () -> settings.minimapTurns, value -> settings.minimapTurns = value))
                .add(flag("minimap_coordinates", RowRules.FREE, defaults.minimapCoordinates, () -> settings.minimapCoordinates, value -> settings.minimapCoordinates = value))
                .add(flag("minimap_biome", RowRules.FREE, defaults.minimapBiome, () -> settings.minimapBiome, value -> settings.minimapBiome = value))
                .add(flag("minimap_marks", RowRules.FREE, defaults.minimapMarks, () -> settings.minimapMarks, value -> settings.minimapMarks = value))
                .add(flag("minimap_creatures", RowRules.FREE, defaults.minimapCreatures, () -> settings.minimapCreatures, value -> settings.minimapCreatures = value));
    }

    private static SettingsPage mapPage(ClientSettings settings) {
        ClientSettings defaults = new ClientSettings();
        return page("map")
                .add(flag("mark_names", RowRules.FREE, defaults.markNames, () -> settings.markNames, value -> settings.markNames = value))
                .add(flag("quill_name", RowRules.FREE, defaults.quillName, () -> settings.quillName, value -> settings.quillName = value));
    }

    private static SettingsPage worldPage(WaybookConfig config) {
        WaybookConfig defaults = new WaybookConfig();
        RowRules rules = new RowRules(WaybookSettings::mayChangeWorld, false, () -> false);
        SettingsPage page = page("world");
        if (!mayChangeWorld()) {
            page.note(Component.translatable("waybook.settings.note.server"));
        }
        return page
                .add(SettingRow.slider(RowText.of("view_radius"), rules, defaults.viewRadius(), WaybookConfig.SMALLEST_RADIUS, WaybookConfig.LARGEST_RADIUS,
                        value -> Component.translatable("waybook.settings.value.chunks", value), config::viewRadius, config::setViewRadius))
                .add(SettingRow.slider(RowText.of("chunks_per_tick"), rules, defaults.chunksPerTick(), 1, WaybookConfig.MOST_CHUNKS_PER_TICK,
                        value -> Component.literal(String.valueOf(value)), config::chunksPerTick, config::setChunksPerTick))
                .add(flag("map_caves", rules, defaults.mapCaves, () -> config.mapCaves, value -> config.mapCaves = value))
                .add(flag("prints_cost_maps", rules, defaults.printsCostMaps, () -> config.printsCostMaps, value -> config.printsCostMaps = value))
                .add(flag("mark_deaths", rules, defaults.markDeaths, () -> config.markDeaths, value -> config.markDeaths = value))
                .add(flag("show_other_holders", rules, defaults.showOtherHolders, () -> config.showOtherHolders, value -> config.showOtherHolders = value))
                .add(flag("keep_atlas_on_death", rules, defaults.keepAtlasOnDeath, () -> config.keepAtlasOnDeath, value -> config.keepAtlasOnDeath = value));
    }

    private static SettingsPage helpPage() {
        SettingsPage page = page("help");
        WaybookKeys.all().forEach(key ->
                page.note(Component.translatable("waybook.settings.note.key", Component.translatable(key.getName()), key.getTranslatedKeyMessage())));
        for (String note : List.of("craft", "store", "print", "marks", "banners", "quill", "copy", "lock", "lectern")) {
            page.note(Component.translatable("waybook.settings.note." + note));
        }
        return page;
    }

    private static SettingRow flag(String key, RowRules rules, boolean defaultValue, BooleanSupplier getter, Consumer<Boolean> setter) {
        return SettingRow.toggle(RowText.of(key), rules, defaultValue, () -> getter.getAsBoolean() ? 1 : 0, value -> setter.accept(value != 0));
    }

    /** The first of the choices is the default. */
    private static <T extends Enum<T>> SettingRow choice(String key, Class<T> type, Supplier<T> getter, Consumer<T> setter) {
        T[] choices = type.getEnumConstants();
        List<Component> names = Arrays.stream(choices).<Component>map(choice ->
                Component.translatable("waybook.settings.value." + key + "." + choice.name().toLowerCase(Locale.ROOT))).toList();
        return SettingRow.choice(RowText.of(key), RowRules.FREE, 0, names, () -> getter.get().ordinal(), index -> setter.accept(choices[index]));
    }
}
