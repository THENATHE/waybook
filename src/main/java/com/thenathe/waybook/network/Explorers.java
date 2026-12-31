package com.thenathe.waybook.network;

import com.thenathe.waybook.Waybook;
import com.thenathe.waybook.WaybookConfig;
import com.thenathe.waybook.item.AtlasItem;
import com.thenathe.waybook.item.AtlasStorage;
import com.thenathe.waybook.item.Sharing;
import com.thenathe.waybook.item.WaybookItems;
import com.thenathe.waybook.mark.Mark;
import com.thenathe.waybook.network.WaybookPayloads.TilePayload;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/** Lets everyone with an atlas map what is around them, and sends each player what they look at. */
public final class Explorers {
    private static final int HOLDERS_INTERVAL_TICKS = 10;
    /** How far from a lectern the atlas on it can still be read, in blocks beyond the usual reach. */
    private static final double LECTERN_REACH = 4.0;

    private final Map<UUID, Explorer> explorers = new HashMap<>();

    public Explorer of(ServerPlayer player) {
        return explorers.computeIfAbsent(player.getUUID(), unused -> new Explorer());
    }

    public void forget(ServerPlayer player) {
        explorers.remove(player.getUUID());
    }

    /** The atlas, if the player has it on them or stands at a lectern with it. */
    public ItemStack findReadable(ServerPlayer player, UUID atlas) {
        ItemStack held = AtlasItem.find(player, atlas);
        if (!held.isEmpty()) {
            return held;
        }
        BlockPos lectern = of(player).lectern();
        if (lectern == null || !player.isWithinBlockInteractionRange(lectern, LECTERN_REACH)) {
            return ItemStack.EMPTY;
        }
        ItemStack onLectern = AtlasLecterns.atlasAt(player.level(), lectern);
        return atlas.equals(onLectern.get(WaybookItems.ATLAS_ID)) ? onLectern : ItemStack.EMPTY;
    }

    public void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Explorer explorer = of(player);
            ItemStack active = AtlasItem.findActive(player);
            UUID atlas = active.get(WaybookItems.ATLAS_ID);
            if (atlas != null && player.isAlive()) {
                explorer.setLastAtlas(atlas);
                if (!active.has(WaybookItems.LOCKED) && !player.isSpectator()) {
                    explorer.explore(player, AtlasStorage.shown(active));
                }
            } else if (atlas == null && player.isAlive()) {
                // They gave it away or put it down, and their next death is none of its business.
                explorer.setLastAtlas(null);
            }
            if (ServerPlayNetworking.canSend(player, TilePayload.TYPE)) {
                sendUpdates(player, explorer);
            }
        }
        if (server.getTickCount() % HOLDERS_INTERVAL_TICKS == 0 && WaybookConfig.get().showOtherHolders) {
            sendHolders(server);
        }
    }

    private void sendUpdates(ServerPlayer player, Explorer explorer) {
        UUID atlas = explorer.watchedAtlas();
        if (atlas == null) {
            return;
        }
        ItemStack readable = findReadable(player, atlas);
        if (readable.isEmpty()) {
            explorer.stopWatching();
        } else {
            explorer.sendUpdates(player, readable);
        }
    }

    private void sendHolders(MinecraftServer server) {
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        for (ServerPlayer player : players) {
            UUID watched = of(player).watchedAtlas();
            if (watched == null) {
                continue;
            }
            ItemStack atlas = findReadable(player, watched);
            UUID group = atlas.get(WaybookItems.JOINED);
            // A quill without a name connects the whole server, where not everybody wants to be found.
            boolean showsPeople = group != null && Sharing.of(atlas).kind() == Sharing.Kind.NAMED;
            List<WaybookPayloads.Holder> holders = !showsPeople ? List.of() : players.stream()
                    .filter(other -> other != player && !other.isSpectator() && !isHidden(other) && hasAtlasOf(other, group))
                    .map(other -> new WaybookPayloads.Holder(other.getUUID(), other.getPlainTextName(), other.level().dimension(), other.getBlockX(), other.getBlockZ()))
                    .toList();
            of(player).sendHolders(player, holders);
        }
    }

    private static boolean hasAtlasOf(ServerPlayer player, UUID group) {
        for (ItemStack stack : player.getInventory()) {
            if (group.equals(stack.get(WaybookItems.JOINED))) {
                return true;
            }
        }
        return false;
    }

    /** What hides a player on vanilla's maps, such as a carved pumpkin, does so here too. */
    private static boolean isHidden(ServerPlayer player) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR && player.getItemBySlot(slot).is(ItemTags.MAP_INVISIBILITY_EQUIPMENT)) {
                return true;
            }
        }
        return false;
    }

    public void markDeath(ServerPlayer player) {
        UUID atlas = of(player).lastAtlas();
        if (atlas != null && WaybookConfig.get().markDeaths) {
            BlockPos pos = player.blockPosition();
            Waybook.surveys().get(atlas).putMark(new Mark(UUID.randomUUID(), Mark.Kind.DEATH, player.level().dimension(),
                    pos.getX(), pos.getY(), pos.getZ(), Mark.DEATH_ICON, 0xFFFFFF, player.getPlainTextName(), false, player.getUUID()));
        }
    }
}
