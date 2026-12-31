package com.thenathe.waybook.item;

import com.mojang.serialization.Codec;
import com.thenathe.waybook.Waybook;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Unit;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;

public final class WaybookItems {
    /** The survey that belongs to this atlas alone. An atlas that was just crafted gets one as soon as it is in an inventory. */
    public static final DataComponentType<UUID> ATLAS_ID = component("atlas_id",
            builder -> builder.persistent(UUIDUtil.CODEC).networkSynchronized(UUIDUtil.STREAM_CODEC));
    public static final DataComponentType<AtlasMaps> MAPS = component("maps",
            builder -> builder.persistent(AtlasMaps.CODEC).networkSynchronized(AtlasMaps.STREAM_CODEC).cacheEncoding());
    /** On an atlas that doesn't take in what its holder sees. */
    public static final DataComponentType<Unit> LOCKED = component("locked",
            builder -> builder.persistent(Unit.CODEC).networkSynchronized(Unit.STREAM_CODEC));
    /** The quill in the atlas, which decides with whom it shares its map. */
    public static final DataComponentType<ItemStackTemplate> QUILL = component("quill",
            builder -> builder.persistent(ItemStackTemplate.CODEC).networkSynchronized(ItemStackTemplate.STREAM_CODEC).cacheEncoding());
    /** The shared survey that the atlas writes in. It follows the quill as soon as the server gets to see the atlas. */
    public static final DataComponentType<UUID> JOINED = component("joined",
            builder -> builder.persistent(UUIDUtil.CODEC).networkSynchronized(UUIDUtil.STREAM_CODEC));
    /** The world's age in ticks when the atlas last changed whose map it shows. */
    public static final DataComponentType<Long> QUILL_MOVED = component("quill_moved",
            builder -> builder.persistent(Codec.LONG).networkSynchronized(ByteBufCodecs.VAR_LONG));
    public static final DataComponentType<AtlasMaps.Count> STORED = component("stored",
            builder -> builder.persistent(AtlasMaps.Count.CODEC).networkSynchronized(AtlasMaps.Count.STREAM_CODEC));
    /** What a fresh copy is still to be filled with. */
    public static final DataComponentType<List<UUID>> COPY_OF = component("copy_of",
            builder -> builder.persistent(Codec.list(UUIDUtil.CODEC)).networkSynchronized(UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list())));
    /** The atlases that were crafted into this one and whose surveys are still to be added to its own. */
    public static final DataComponentType<List<UUID>> TO_ABSORB = component("to_absorb",
            builder -> builder.persistent(Codec.list(UUIDUtil.CODEC)).networkSynchronized(UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list())));

    public static final AtlasItem ATLAS = Registry.register(BuiltInRegistries.ITEM, Waybook.id("atlas"), new AtlasItem(new Item.Properties()
            .setId(ResourceKey.create(Registries.ITEM, Waybook.id("atlas")))
            .stacksTo(1)
            .component(MAPS, AtlasMaps.EMPTY)));

    public static final QuillItem QUILL_ITEM = Registry.register(BuiltInRegistries.ITEM, Waybook.id("quill"), new QuillItem(new Item.Properties()
            .setId(ResourceKey.create(Registries.ITEM, Waybook.id("quill")))));

    private WaybookItems() {
    }

    public static void register() {
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, Waybook.id("atlas"), AtlasRecipe.SERIALIZER);
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.insertAfter(Items.MAP, ATLAS, QUILL_ITEM));
    }

    private static <T> DataComponentType<T> component(String name, UnaryOperator<DataComponentType.Builder<T>> settings) {
        return Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, Waybook.id(name), settings.apply(DataComponentType.builder()).build());
    }
}
