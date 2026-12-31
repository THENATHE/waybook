package com.thenathe.waybook.item;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/** Goes in an atlas and connects it with every other that has a quill of the same name. */
public final class QuillItem extends Item {
    QuillItem(Item.Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack quill, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
        lines.accept(Component.translatable(quill.has(DataComponents.CUSTOM_NAME) ? "item.waybook.quill.named" : "item.waybook.quill.unnamed").withStyle(ChatFormatting.GRAY));
    }
}
