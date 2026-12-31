package com.thenathe.waybook.network;

import com.thenathe.waybook.Waybook;
import com.thenathe.waybook.item.AtlasItem;
import com.thenathe.waybook.item.AtlasMaps;
import com.thenathe.waybook.item.AtlasStorage;
import com.thenathe.waybook.item.MapPrinter;
import com.thenathe.waybook.item.Sharing;
import com.thenathe.waybook.item.WaybookItems;
import com.thenathe.waybook.mark.Mark;
import com.thenathe.waybook.network.WaybookPayloads.LockPayload;
import com.thenathe.waybook.network.WaybookPayloads.PrintPayload;
import com.thenathe.waybook.network.WaybookPayloads.PutMarkPayload;
import com.thenathe.waybook.network.WaybookPayloads.QuillPayload;
import com.thenathe.waybook.network.WaybookPayloads.RemoveMarkPayload;
import com.thenathe.waybook.network.WaybookPayloads.StoreMapsPayload;
import com.thenathe.waybook.network.WaybookPayloads.TakeFromLecternPayload;
import com.thenathe.waybook.network.WaybookPayloads.TakeMapPayload;
import com.thenathe.waybook.network.WaybookPayloads.TeleportPayload;
import com.thenathe.waybook.network.WaybookPayloads.WatchPayload;
import com.thenathe.waybook.survey.Layers;
import com.thenathe.waybook.survey.Survey;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/** What players ask for from the atlas screen. Everything is checked against what they really hold or stand at. */
public final class Requests {
    private static final int WORLD_EDGE = 30_000_000;

    private Requests() {
    }

    public static void register() {
        ServerPlayNetworking.registerGlobalReceiver(WatchPayload.TYPE, (payload, context) -> {
            if (!Waybook.explorers().findReadable(context.player(), payload.atlas()).isEmpty()) {
                Waybook.explorers().of(context.player()).watch(payload);
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(PutMarkPayload.TYPE, (payload, context) -> {
            ItemStack atlas = Waybook.explorers().findReadable(context.player(), payload.atlas());
            if (!atlas.isEmpty()) {
                putMark(context.player(), atlas, payload.mark());
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(RemoveMarkPayload.TYPE, (payload, context) -> {
            ItemStack atlas = Waybook.explorers().findReadable(context.player(), payload.atlas());
            if (!atlas.isEmpty()) {
                removeMark(context.player(), atlas, payload.mark());
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(TakeMapPayload.TYPE, (payload, context) -> takeMap(context.player(), payload));
        ServerPlayNetworking.registerGlobalReceiver(StoreMapsPayload.TYPE, (payload, context) -> storeMaps(context.player(), payload));
        ServerPlayNetworking.registerGlobalReceiver(PrintPayload.TYPE, (payload, context) -> {
            ItemStack atlas = Waybook.explorers().findReadable(context.player(), payload.atlas());
            if (!atlas.isEmpty()) {
                MapPrinter.print(context.player(), atlas, payload.first(), payload.columns(), payload.rows(), payload.finished());
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(LockPayload.TYPE, (payload, context) -> {
            ItemStack atlas = AtlasItem.find(context.player(), payload.atlas());
            if (!atlas.isEmpty()) {
                AtlasItem.setLocked(atlas, payload.locked());
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(QuillPayload.TYPE, (payload, context) -> moveQuill(context.player(), payload));
        ServerPlayNetworking.registerGlobalReceiver(TeleportPayload.TYPE, (payload, context) -> teleport(context.player(), payload));
        ServerPlayNetworking.registerGlobalReceiver(TakeFromLecternPayload.TYPE, (payload, context) ->
                AtlasLecterns.take(context.player(), payload.lectern()));
    }

    private static boolean isOperator(ServerPlayer player) {
        return Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack());
    }

    /** A new mark is always a pin. Of an existing one only the name, the look and who sees it can change. */
    private static void putMark(ServerPlayer player, ItemStack atlas, Mark mark) {
        Survey own = AtlasStorage.own(atlas);
        Survey shown = AtlasStorage.shown(atlas);
        Sharing sharing = Sharing.of(atlas);
        Mark existing = own.mark(mark.id()) != null ? own.mark(mark.id()) : shown.mark(mark.id());
        String name = Mark.shorten(mark.name());
        Mark changed;
        if (!mayChange(existing, shown.mark(mark.id()), player.getUUID(), isOperator(player), sharing)) {
            return;
        }
        if (existing != null) {
            boolean isPublic = mark.isPublic() || !existing.mayBeHiddenBy(player.getUUID(), sharing);
            UUID creator = existing.creator().equals(Util.NIL_UUID) ? player.getUUID() : existing.creator();
            changed = existing.withLook(name, mark.icon(), mark.color()).sharedBy(isPublic, creator);
        } else if (Math.abs(mark.x()) <= WORLD_EDGE && Math.abs(mark.z()) <= WORLD_EDGE) {
            changed = new Mark(mark.id(), Mark.Kind.PIN, mark.dimension(), mark.x(), mark.y(), mark.z(), mark.icon(), mark.color(), name,
                    mark.isPublic(), player.getUUID());
        } else {
            return;
        }
        // Private marks stay with the atlas, and only what everyone may see goes to the group.
        Survey home = changed.isPublic() ? shown : own;
        Survey other = home == own ? shown : own;
        if (!home.putMark(changed)) {
            player.sendOverlayMessage(Component.translatable("waybook.marks.too_many", Survey.MOST_MARKS));
        } else if (other != home) {
            other.removeMark(changed.id());
        }
    }

    /**
     * An atlas that was in a group before keeps copies of the group's marks. Changing such a copy must not be a way around
     * who may change the mark that the group still has.
     */
    static boolean mayChange(@Nullable Mark existing, @Nullable Mark inGroup, UUID player, boolean isOperator, Sharing sharing) {
        return (existing == null || existing.mayBeChangedBy(player, isOperator, sharing))
                && (inGroup == null || inGroup.mayBeChangedBy(player, isOperator, sharing));
    }

    private static void removeMark(ServerPlayer player, ItemStack atlas, UUID id) {
        for (Survey survey : List.of(AtlasStorage.own(atlas), AtlasStorage.shown(atlas))) {
            Mark mark = survey.mark(id);
            if (mark != null && mark.mayBeChangedBy(player.getUUID(), isOperator(player), Sharing.of(atlas))) {
                survey.removeMark(id);
            }
        }
    }

    private static void takeMap(ServerPlayer player, TakeMapPayload payload) {
        ItemStack atlas = AtlasItem.find(player, payload.atlas());
        if (!atlas.isEmpty()) {
            player.getInventory().placeItemBackInInventory(AtlasStorage.takeOut(atlas, payload.number().orElse(null)), Prediction.SERVER_ONLY);
        }
    }

    private static void storeMaps(ServerPlayer player, StoreMapsPayload payload) {
        ItemStack atlas = AtlasItem.find(player, payload.atlas());
        if (atlas.isEmpty()) {
            return;
        }
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (AtlasMaps.isFilledMap(stack)) {
                AtlasItem.putIn(atlas, stack, player);
            }
        }
    }

    private static void moveQuill(ServerPlayer player, QuillPayload payload) {
        ItemStack atlas = AtlasItem.find(player, payload.atlas());
        if (atlas.isEmpty() || atlas.has(WaybookItems.QUILL) != payload.out() || AtlasItem.quillWait(atlas, player.level()) > 0) {
            return;
        }
        if (payload.out()) {
            ItemStack quill = AtlasItem.quill(atlas);
            AtlasItem.setQuill(atlas, ItemStack.EMPTY);
            player.getInventory().placeItemBackInInventory(quill, Prediction.SERVER_ONLY);
        } else {
            for (ItemStack stack : player.getInventory()) {
                if (stack.is(WaybookItems.QUILL_ITEM)) {
                    AtlasItem.setQuill(atlas, stack.split(1));
                    break;
                }
            }
        }
        AtlasStorage.settle(atlas, player.level());
    }

    private static void teleport(ServerPlayer player, TeleportPayload payload) {
        ServerLevel level = player.level().getServer().getLevel(payload.dimension());
        if (level == null || !isOperator(player) || !level.getWorldBorder().isWithinBounds(payload.x(), payload.z())) {
            return;
        }
        level.getChunk(payload.x() >> 4, payload.z() >> 4);
        int y = payload.layer() == Layers.SURFACE
                ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, payload.x(), payload.z())
                : findFloor(level, payload.x(), payload.z(), Layers.bottom(level, payload.layer()));
        player.teleportTo(level, payload.x() + 0.5, y, payload.z() + 0.5, Set.of(), player.getYRot(), player.getXRot(), true);
    }

    /** The lowest place to stand from this height up, or else simply this height. */
    private static int findFloor(ServerLevel level, int x, int z, int fromY) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int top = level.getMinY() + level.getLogicalHeight() - 2;
        for (int y = Math.max(fromY, level.getMinY() + 1); y < top; y++) {
            boolean floor = !level.getBlockState(pos.set(x, y - 1, z)).getCollisionShape(level, pos).isEmpty();
            boolean room = level.getBlockState(pos.set(x, y, z)).isAir() && level.getBlockState(pos.set(x, y + 1, z)).isAir();
            if (floor && room) {
                return y;
            }
        }
        return fromY;
    }
}
