package com.thenathe.waybook.network;

import com.thenathe.waybook.Waybook;
import com.thenathe.waybook.item.AtlasStorage;
import com.thenathe.waybook.item.WaybookItems;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.entity.LecternBlockEntity;

/**
 * Atlases on lecterns. The item tag {@code lectern_books} lets them be put there; vanilla's screen only knows written books,
 * so opening and taking them is done here.
 */
public final class AtlasLecterns {
    private AtlasLecterns() {
    }

    public static void register() {
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!(player instanceof ServerPlayer reader) || player.isSpectator()) {
                return InteractionResult.PASS;
            }
            ItemStack atlas = atlasAt(reader.level(), hit.getBlockPos());
            if (atlas.isEmpty()) {
                return InteractionResult.PASS;
            }
            if (player.isSecondaryUseActive()) {
                if (!player.getItemInHand(hand).isEmpty()) {
                    return InteractionResult.PASS;
                }
                take(reader, hit.getBlockPos());
            } else {
                Waybook.open(reader, atlas, hit.getBlockPos());
            }
            return InteractionResult.SUCCESS;
        });
    }

    static ItemStack atlasAt(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof LecternBlockEntity lectern) || !lectern.getBook().is(WaybookItems.ATLAS)) {
            return ItemStack.EMPTY;
        }
        AtlasStorage.settle(lectern.getBook(), level);
        return lectern.getBook();
    }

    static void take(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.level();
        if (!player.isWithinBlockInteractionRange(pos, 4.0) || !player.mayBuild() || !level.mayInteract(player, pos) || atlasAt(level, pos).isEmpty()) {
            return;
        }
        LecternBlockEntity lectern = (LecternBlockEntity) level.getBlockEntity(pos);
        ItemStack atlas = lectern.getBook().copy();
        lectern.clearContent();
        LecternBlock.resetBookState(player, level, pos, level.getBlockState(pos), false);
        player.getInventory().placeItemBackInInventory(atlas, Prediction.SERVER_ONLY);
    }
}
