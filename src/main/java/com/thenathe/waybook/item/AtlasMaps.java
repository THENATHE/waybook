package com.thenathe.waybook.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;

/**
 * Maps that were crafted into an atlas and are on their way to its place in the world, where the others are kept. Atlases of
 * Waybook 0.1 have all of theirs here.
 */
public record AtlasMaps(List<ItemStackTemplate> maps) {
    public static final AtlasMaps EMPTY = new AtlasMaps(List.of());
    public static final Codec<AtlasMaps> CODEC = ItemStackTemplate.CODEC.listOf().xmap(AtlasMaps::new, AtlasMaps::maps);
    public static final StreamCodec<RegistryFriendlyByteBuf, AtlasMaps> STREAM_CODEC =
            ItemStackTemplate.STREAM_CODEC.apply(ByteBufCodecs.list()).map(AtlasMaps::new, AtlasMaps::maps);

    /** How many maps are kept for an atlas, for its tooltip and so that clients know when it is full. */
    public record Count(int filled, int empty) {
        public static final Count NONE = new Count(0, 0);
        static final Codec<Count> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.optionalFieldOf("filled", 0).forGetter(Count::filled),
                Codec.INT.optionalFieldOf("empty", 0).forGetter(Count::empty)
        ).apply(instance, Count::new));
        static final StreamCodec<RegistryFriendlyByteBuf, Count> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Count::filled,
                ByteBufCodecs.VAR_INT, Count::empty,
                Count::new);

        public int total() {
            return filled + empty;
        }
    }

    public AtlasMaps {
        maps = List.copyOf(maps);
    }

    public static boolean isFilledMap(ItemStack stack) {
        return stack.is(Items.FILLED_MAP) && stack.has(DataComponents.MAP_ID);
    }

    /** Whether it can be kept in an atlas: any map, empty or not. */
    public static boolean isMap(ItemStack stack) {
        return stack.is(Items.MAP) || isFilledMap(stack);
    }
}
