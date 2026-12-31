package com.thenathe.waybook.item;

import com.thenathe.waybook.Waybook;
import com.thenathe.waybook.WaybookConfig;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Atlases that stay with a player who dies, if the server wants that. They are saved with the player until the respawn. */
public final class KeptAtlases {
    private static final AttachmentType<List<ItemStack>> KEPT = AttachmentRegistry.create(Waybook.id("kept_atlases"),
            builder -> builder.persistent(ItemStack.CODEC.listOf()).copyOnDeath());

    private KeptAtlases() {
    }

    /** Makes the class known to the game early enough for loading players. */
    public static void register() {
    }

    /** Before the inventory is dropped, or put in a grave by another mod. */
    public static void setAside(ServerPlayer player) {
        if (!WaybookConfig.get().keepAtlasOnDeath) {
            return;
        }
        List<ItemStack> kept = new ArrayList<>(player.getAttachedOrElse(KEPT, List.of()));
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (inventory.getItem(slot).is(WaybookItems.ATLAS)) {
                kept.add(inventory.removeItemNoUpdate(slot));
            }
        }
        if (!kept.isEmpty()) {
            player.setAttached(KEPT, kept);
        }
    }

    /** To be called every tick: right after a respawn, what was set aside may not have moved to the new player yet. */
    public static void giveBack(ServerPlayer player) {
        if (player.isAlive() && player.hasAttached(KEPT)) {
            player.removeAttached(KEPT).forEach(atlas -> player.getInventory().placeItemBackInInventory(atlas, Prediction.SERVER_ONLY));
        }
    }
}
