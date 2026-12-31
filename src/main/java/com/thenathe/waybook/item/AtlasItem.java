package com.thenathe.waybook.item;

import com.thenathe.waybook.Waybook;
import com.thenathe.waybook.survey.StoredMaps;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Unit;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

public final class AtlasItem extends Item {
    /** Every change of the quill merges two whole maps, so it can't be put in and taken out again and again. */
    private static final int QUILL_REST_TICKS = 20 * 10;

    AtlasItem(Item.Properties properties) {
        super(properties);
    }

    /** The atlas that a player maps with and sees on the minimap: one in the hands, else the first on the hotbar or behind it. */
    public static ItemStack findActive(Player player) {
        for (InteractionHand hand : InteractionHand.values()) {
            if (isReady(player.getItemInHand(hand))) {
                return player.getItemInHand(hand);
            }
        }
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            if (isReady(player.getInventory().getItem(slot))) {
                return player.getInventory().getItem(slot);
            }
        }
        return ItemStack.EMPTY;
    }

    public static ItemStack find(Player player, UUID atlas) {
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (atlas.equals(inventory.getItem(slot).get(WaybookItems.ATLAS_ID))) {
                return inventory.getItem(slot);
            }
        }
        ItemStack carried = player.containerMenu.getCarried();
        return atlas.equals(carried.get(WaybookItems.ATLAS_ID)) ? carried : ItemStack.EMPTY;
    }

    /** Of all atlases that the player carries. */
    public static List<UUID> ids(Player player) {
        List<UUID> ids = new ArrayList<>();
        for (ItemStack stack : player.getInventory()) {
            if (isReady(stack)) {
                ids.add(stack.get(WaybookItems.ATLAS_ID));
            }
        }
        return ids;
    }

    private static boolean isReady(ItemStack stack) {
        return stack.is(WaybookItems.ATLAS) && stack.has(WaybookItems.ATLAS_ID);
    }

    /** The survey that the atlas shows: that of its quill, or else its own. */
    public static @Nullable UUID shownId(ItemStack atlas) {
        UUID joined = atlas.get(WaybookItems.JOINED);
        return joined != null ? joined : atlas.get(WaybookItems.ATLAS_ID);
    }

    @Override
    public void inventoryTick(ItemStack atlas, ServerLevel level, Entity owner, @Nullable EquipmentSlot slot) {
        if (owner instanceof ServerPlayer) {
            AtlasStorage.settle(atlas, level);
        }
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack atlas = player.getItemInHand(hand);
        if (player instanceof ServerPlayer serverPlayer) {
            if (player.isSecondaryUseActive()) {
                setLocked(atlas, !atlas.has(WaybookItems.LOCKED));
                serverPlayer.sendOverlayMessage(Component.translatable(atlas.has(WaybookItems.LOCKED) ? "item.waybook.atlas.now_locked" : "item.waybook.atlas.now_unlocked"));
            } else {
                AtlasStorage.settle(atlas, serverPlayer.level());
                Waybook.open(serverPlayer, atlas, null);
            }
        }
        return InteractionResult.SUCCESS;
    }

    public static void setLocked(ItemStack atlas, boolean locked) {
        if (locked) {
            atlas.set(WaybookItems.LOCKED, Unit.INSTANCE);
        } else {
            atlas.remove(WaybookItems.LOCKED);
        }
    }

    /** On a banner without a name, puts it on everybody's map or takes it off again. Those with a name are always there. */
    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!context.getClickedBlockState().is(BlockTags.BANNERS)) {
            return super.useOn(context);
        }
        if (context.getLevel() instanceof ServerLevel level && !Waybook.surveys().banners().toggle(level, context.getClickedPos())
                && context.getPlayer() instanceof ServerPlayer player) {
            player.sendOverlayMessage(Component.translatable("waybook.banner.always"));
        }
        return InteractionResult.SUCCESS;
    }

    // Putting maps and quills in and taking them out in an inventory, as with a bundle

    /** In the creative inventory only the client knows of a click, and it can't move what is kept in the world. */
    private static boolean isCreativeInventory(Player player) {
        return player.level().isClientSide() && player.hasInfiniteMaterials() && player.containerMenu == player.inventoryMenu;
    }

    @Override
    public boolean overrideOtherStackedOnMe(ItemStack atlas, ItemStack other, Slot slot, ClickAction action, Player player, SlotAccess carried) {
        if (!slot.allowModification(player)) {
            return false;
        }
        if (other.is(WaybookItems.QUILL_ITEM)) {
            putQuillIn(atlas, other, carried, player);
            return true;
        }
        if (isCreativeInventory(player)) {
            return false;
        }
        if (AtlasMaps.isMap(other)) {
            putIn(atlas, other, player);
            return true;
        }
        if (action == ClickAction.SECONDARY && other.isEmpty() && atlas.getOrDefault(WaybookItems.STORED, AtlasMaps.Count.NONE).total() > 0) {
            // Which map comes out is only known to the server, which tells the client.
            if (player instanceof ServerPlayer serverPlayer) {
                AtlasStorage.settle(atlas, serverPlayer.level());
                carried.set(AtlasStorage.takeLast(atlas));
            }
            player.playSound(SoundEvents.BUNDLE_REMOVE_ONE, 0.8F, 1.0F);
            return true;
        }
        return false;
    }

    @Override
    public boolean overrideStackedOnOther(ItemStack atlas, Slot slot, ClickAction action, Player player) {
        if (action != ClickAction.PRIMARY || !AtlasMaps.isMap(slot.getItem()) || isCreativeInventory(player)) {
            return false;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            AtlasStorage.settle(atlas, serverPlayer.level());
        }
        int room = StoredMaps.MOST - atlas.getOrDefault(WaybookItems.STORED, AtlasMaps.Count.NONE).total();
        putIn(atlas, slot.safeTake(slot.getItem().getCount(), room, player), player);
        return true;
    }

    /** Puts in as many of the stack as there is room for. */
    public static void putIn(ItemStack atlas, ItemStack maps, Player player) {
        if (player instanceof ServerPlayer serverPlayer) {
            AtlasStorage.settle(atlas, serverPlayer.level());
        }
        AtlasMaps.Count before = atlas.getOrDefault(WaybookItems.STORED, AtlasMaps.Count.NONE);
        int moved = Math.min(maps.getCount(), StoredMaps.MOST - before.total());
        if (moved <= 0) {
            player.playSound(SoundEvents.BUNDLE_INSERT_FAIL);
            return;
        }
        ItemStack arriving = maps.split(moved);
        if (player instanceof ServerPlayer serverPlayer) {
            AtlasStorage.store(atlas, arriving, serverPlayer.level());
            AtlasStorage.updateCount(atlas);
        } else {
            boolean filled = AtlasMaps.isFilledMap(arriving);
            atlas.set(WaybookItems.STORED, new AtlasMaps.Count(before.filled() + (filled ? moved : 0), before.empty() + (filled ? 0 : moved)));
        }
        player.playSound(SoundEvents.BUNDLE_INSERT, 0.8F, 1.0F);
    }

    // The quill

    /** How many seconds it still takes until the quill can be put in, swapped or taken out. */
    public static int quillWait(ItemStack atlas, Level level) {
        return quillWait(atlas.get(WaybookItems.QUILL_MOVED), level.getGameTime());
    }

    static int quillWait(@Nullable Long moved, long now) {
        // A time in the future is that of another world.
        if (moved == null || moved > now) {
            return 0;
        }
        return (int) Math.ceilDiv(Math.max(0, moved + QUILL_REST_TICKS - now), 20L);
    }

    /** One that is in the atlas already is swapped for a single new one. */
    private static void putQuillIn(ItemStack atlas, ItemStack quill, SlotAccess carried, Player player) {
        ItemStack old = quill(atlas);
        if (!old.isEmpty() && quill.getCount() > 1 || quillWait(atlas, player.level()) > 0) {
            player.playSound(SoundEvents.BUNDLE_INSERT_FAIL);
            return;
        }
        setQuill(atlas, quill.split(1));
        if (!old.isEmpty()) {
            carried.set(old);
        }
        player.playSound(SoundEvents.BUNDLE_INSERT, 0.8F, 1.0F);
    }

    public static ItemStack quill(ItemStack atlas) {
        ItemStackTemplate quill = atlas.get(WaybookItems.QUILL);
        return quill == null ? ItemStack.EMPTY : quill.create();
    }

    public static void setQuill(ItemStack atlas, ItemStack quill) {
        if (quill.isEmpty()) {
            atlas.remove(WaybookItems.QUILL);
        } else {
            atlas.set(WaybookItems.QUILL, ItemStackTemplate.fromNonEmptyStack(quill, 1));
        }
    }

    /** Shift and the right button on an atlas in a slot. An ordinary click must not change whose map it is. */
    public static boolean pullQuillOut(Slot slot, Player player) {
        ItemStack atlas = slot.getItem();
        if (!atlas.is(WaybookItems.ATLAS) || !atlas.has(WaybookItems.QUILL) || !player.containerMenu.getCarried().isEmpty()
                || !slot.allowModification(player)) {
            return false;
        }
        if (quillWait(atlas, player.level()) > 0) {
            player.playSound(SoundEvents.BUNDLE_INSERT_FAIL);
            return true;
        }
        player.containerMenu.setCarried(quill(atlas));
        setQuill(atlas, ItemStack.EMPTY);
        slot.setChanged();
        player.playSound(SoundEvents.BUNDLE_REMOVE_ONE, 0.8F, 1.0F);
        return true;
    }

    @Override
    public void appendHoverText(ItemStack atlas, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
        AtlasMaps.Count count = atlas.getOrDefault(WaybookItems.STORED, AtlasMaps.Count.NONE);
        if (count.filled() > 0) {
            lines.accept(Component.translatable(count.filled() == 1 ? "item.waybook.atlas.map" : "item.waybook.atlas.maps", count.filled()).withStyle(ChatFormatting.GRAY));
        }
        if (count.empty() > 0) {
            lines.accept(Component.translatable(count.empty() == 1 ? "item.waybook.atlas.empty_map" : "item.waybook.atlas.empty_maps", count.empty()).withStyle(ChatFormatting.GRAY));
        }
        if (atlas.has(WaybookItems.LOCKED)) {
            lines.accept(Component.translatable("item.waybook.atlas.locked").withStyle(ChatFormatting.GRAY));
        }
    }
}
