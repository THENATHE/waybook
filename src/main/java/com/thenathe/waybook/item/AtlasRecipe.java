package com.thenathe.waybook.item;

import com.mojang.serialization.MapCodec;
import com.thenathe.waybook.Waybook;
import com.thenathe.waybook.survey.StoredMaps;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * What can be done with an atlas on a crafting table: make one that already has maps in it, put maps or a quill in, combine
 * several, or copy one with a book.
 */
public final class AtlasRecipe extends CustomRecipe {
    private static final AtlasRecipe INSTANCE = new AtlasRecipe();
    private static final TagKey<Item> BINDING = TagKey.create(Registries.ITEM, Waybook.id("atlas_binding"));
    static final RecipeSerializer<AtlasRecipe> SERIALIZER =
            new RecipeSerializer<>(MapCodec.unit(INSTANCE), StreamCodec.<RegistryFriendlyByteBuf, AtlasRecipe>unit(INSTANCE));

    /** What lies on the table, if there is nothing else among it. */
    private record Ingredients(List<ItemStack> atlases, List<ItemStack> maps, List<ItemStack> quills, int books, int bindings) {
        private static @Nullable Ingredients of(CraftingInput input) {
            List<ItemStack> atlases = new ArrayList<>();
            List<ItemStack> maps = new ArrayList<>();
            List<ItemStack> quills = new ArrayList<>();
            int books = 0;
            int bindings = 0;
            for (ItemStack stack : input.items()) {
                if (stack.is(WaybookItems.ATLAS)) {
                    atlases.add(stack);
                } else if (AtlasMaps.isMap(stack)) {
                    maps.add(stack);
                } else if (stack.is(WaybookItems.QUILL_ITEM)) {
                    quills.add(stack);
                } else if (stack.is(Items.BOOK)) {
                    books++;
                } else if (stack.is(BINDING)) {
                    bindings++;
                } else if (!stack.isEmpty()) {
                    return null;
                }
            }
            return new Ingredients(atlases, maps, quills, books, bindings);
        }

        private boolean makesNew() {
            return atlases.isEmpty() && !maps.isEmpty() && maps.stream().allMatch(AtlasMaps::isFilledMap) && quills.isEmpty() && books == 1 && bindings == 1;
        }

        private boolean copies() {
            return atlases.size() == 1 && atlases.getFirst().has(WaybookItems.ATLAS_ID) && maps.isEmpty() && quills.isEmpty() && books == 1 && bindings == 0;
        }

        private boolean adds() {
            boolean roomForQuill = quills.isEmpty() || quills.size() == 1 && atlases.stream().noneMatch(atlas -> atlas.has(WaybookItems.QUILL));
            return !atlases.isEmpty() && atlases.size() + maps.size() + quills.size() > 1 && roomForQuill && books == 0 && bindings == 0;
        }

        /** The first of the atlases that has a quill keeps it. */
        private @Nullable ItemStack quillKeeper() {
            return atlases.stream().filter(atlas -> atlas.has(WaybookItems.QUILL)).findFirst().orElse(null);
        }

        private int mapCount() {
            return arriving().size() + atlases.stream().mapToInt(atlas -> atlas.getOrDefault(WaybookItems.STORED, AtlasMaps.Count.NONE).total()).sum();
        }

        /** The loose maps, together with those that are still on one of the atlases. */
        private List<ItemStackTemplate> arriving() {
            List<ItemStackTemplate> all = new ArrayList<>();
            atlases.forEach(atlas -> all.addAll(atlas.getOrDefault(WaybookItems.MAPS, AtlasMaps.EMPTY).maps()));
            maps.forEach(map -> all.add(ItemStackTemplate.fromNonEmptyStack(map.copyWithCount(1))));
            return all;
        }
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        Ingredients ingredients = Ingredients.of(input);
        if (ingredients == null || ingredients.mapCount() > StoredMaps.MOST) {
            return false;
        }
        if (!ingredients.quills().isEmpty() && ingredients.atlases().stream().anyMatch(atlas -> AtlasItem.quillWait(atlas, level) > 0)) {
            return false;
        }
        return ingredients.makesNew() || ingredients.copies() || ingredients.adds();
    }

    @Override
    public ItemStack assemble(CraftingInput input) {
        Ingredients ingredients = Ingredients.of(input);
        if (ingredients == null) {
            return ItemStack.EMPTY;
        }
        if (ingredients.makesNew()) {
            ItemStack atlas = new ItemStack(WaybookItems.ATLAS);
            atlas.set(WaybookItems.MAPS, new AtlasMaps(ingredients.arriving()));
            return atlas;
        }
        if (ingredients.copies()) {
            return copyOf(ingredients.atlases().getFirst());
        }
        ItemStack atlas = ingredients.atlases().getFirst().copyWithCount(1);
        atlas.set(WaybookItems.MAPS, new AtlasMaps(ingredients.arriving()));
        combineSurveys(atlas, ingredients.atlases());
        ItemStack quillKeeper = ingredients.quillKeeper();
        if (quillKeeper != null) {
            atlas.set(WaybookItems.QUILL, quillKeeper.get(WaybookItems.QUILL));
        } else if (!ingredients.quills().isEmpty()) {
            AtlasItem.setQuill(atlas, ingredients.quills().getFirst());
        }
        return atlas;
    }

    /** An atlas of its own that starts with the same land and public marks. The maps and the quill stay in the original. */
    private static ItemStack copyOf(ItemStack original) {
        ItemStack copy = new ItemStack(WaybookItems.ATLAS);
        List<UUID> surveys = new ArrayList<>(List.of(original.get(WaybookItems.ATLAS_ID)));
        if (original.has(WaybookItems.JOINED)) {
            surveys.add(original.get(WaybookItems.JOINED));
        }
        copy.set(WaybookItems.COPY_OF, surveys);
        return copy;
    }

    private static void combineSurveys(ItemStack result, List<ItemStack> atlases) {
        List<UUID> toAbsorb = new ArrayList<>();
        List<UUID> toCopy = new ArrayList<>();
        for (ItemStack atlas : atlases) {
            UUID id = atlas.get(WaybookItems.ATLAS_ID);
            if (id != null && !result.has(WaybookItems.ATLAS_ID)) {
                result.set(WaybookItems.ATLAS_ID, id);
            } else if (id != null && !id.equals(result.get(WaybookItems.ATLAS_ID))) {
                toAbsorb.add(id);
                if (atlas.has(WaybookItems.JOINED)) {
                    // As if its quill had been taken out first, which leaves an atlas with everything it could see.
                    toCopy.add(atlas.get(WaybookItems.JOINED));
                }
            }
            toAbsorb.addAll(atlas.getOrDefault(WaybookItems.TO_ABSORB, List.of()));
            toCopy.addAll(atlas.getOrDefault(WaybookItems.COPY_OF, List.of()));
        }
        if (!toAbsorb.isEmpty()) {
            result.set(WaybookItems.TO_ABSORB, toAbsorb);
        }
        if (!toCopy.isEmpty()) {
            result.set(WaybookItems.COPY_OF, toCopy);
        }
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
        NonNullList<ItemStack> remaining = NonNullList.withSize(input.size(), ItemStack.EMPTY);
        Ingredients ingredients = Ingredients.of(input);
        for (int slot = 0; slot < input.size(); slot++) {
            ItemStack stack = input.getItem(slot);
            ItemStackTemplate remainder = stack.getItem().getCraftingRemainder();
            if (remainder != null) {
                remaining.set(slot, remainder.create());
            } else if (stack.is(WaybookItems.ATLAS) && ingredients != null && ingredients.copies()) {
                remaining.set(slot, stack.copyWithCount(1));
            } else if (stack.has(WaybookItems.QUILL) && ingredients != null && stack != ingredients.quillKeeper()) {
                remaining.set(slot, AtlasItem.quill(stack));
            }
        }
        return remaining;
    }

    @Override
    public RecipeSerializer<AtlasRecipe> getSerializer() {
        return SERIALIZER;
    }
}
