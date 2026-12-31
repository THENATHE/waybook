package com.thenathe.waybook.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.thenathe.waybook.Waybook;
import com.thenathe.waybook.client.screen.AtlasScreen;
import com.thenathe.waybook.item.AtlasItem;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public final class WaybookKeys {
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Waybook.id("waybook"));
    private static final KeyMapping OPEN = register("open", InputConstants.KEY_M);
    private static final KeyMapping TOGGLE_MINIMAP = register("toggle_minimap", InputConstants.UNKNOWN.getValue());
    private static final KeyMapping ZOOM_IN = register("zoom_in", InputConstants.KEY_EQUALS);
    private static final KeyMapping ZOOM_OUT = register("zoom_out", InputConstants.KEY_MINUS);

    private WaybookKeys() {
    }

    private static KeyMapping register(String name, int key) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping("key.waybook." + name, key, CATEGORY));
    }

    static List<KeyMapping> all() {
        return List.of(OPEN, TOGGLE_MINIMAP, ZOOM_IN, ZOOM_OUT);
    }

    public static boolean isOpenKey(KeyEvent event) {
        return OPEN.matches(event);
    }

    static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (OPEN.consumeClick()) {
                open(client);
            }
            while (TOGGLE_MINIMAP.consumeClick()) {
                ClientSettings settings = ClientSettings.get();
                settings.minimap = !settings.minimap;
                settings.save();
            }
            while (ZOOM_IN.consumeClick()) {
                ClientSettings.get().zoomMinimap(-1);
            }
            while (ZOOM_OUT.consumeClick()) {
                ClientSettings.get().zoomMinimap(1);
            }
        });
    }

    private static void open(Minecraft client) {
        if (client.player == null || client.gui.screen() != null) {
            return;
        }
        ItemStack atlas = AtlasItem.findActive(client.player);
        if (atlas.isEmpty()) {
            client.player.sendOverlayMessage(Component.translatable("waybook.no_atlas"));
        } else {
            client.gui.setScreen(AtlasScreen.of(atlas, client.player));
        }
    }
}
