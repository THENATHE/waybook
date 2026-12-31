package com.thenathe.waybook.client.hud;

import com.thenathe.waybook.item.AtlasItem;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Where the atlas has to be for the minimap to show. */
public enum MinimapWhen {
    INVENTORY,
    HOTBAR,
    HANDS;

    ItemStack findAtlas(Player player) {
        ItemStack atlas = AtlasItem.findActive(player);
        if (this == INVENTORY || atlas.isEmpty() || isInHand(player, atlas)) {
            return atlas;
        }
        if (this == HOTBAR) {
            for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
                if (player.getInventory().getItem(slot) == atlas) {
                    return atlas;
                }
            }
        }
        return ItemStack.EMPTY;
    }

    private static boolean isInHand(Player player, ItemStack atlas) {
        return player.getItemInHand(InteractionHand.MAIN_HAND) == atlas || player.getItemInHand(InteractionHand.OFF_HAND) == atlas;
    }
}
