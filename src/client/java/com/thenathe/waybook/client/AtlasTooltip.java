package com.thenathe.waybook.client;

import com.thenathe.waybook.client.screen.SharingText;
import com.thenathe.waybook.item.AtlasItem;
import com.thenathe.waybook.item.Sharing;
import com.thenathe.waybook.item.WaybookItems;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** The lines of an atlas's tooltip that depend on this player's settings. */
final class AtlasTooltip {
    private AtlasTooltip() {
    }

    static void addTo(ItemStack stack, List<Component> lines) {
        if (!stack.is(WaybookItems.ATLAS) || lines.isEmpty()) {
            return;
        }
        Sharing sharing = Sharing.of(stack);
        lines.add(1, SharingText.nameOf(sharing).withStyle(ChatFormatting.GRAY));
        Level level = Minecraft.getInstance().level;
        int wait = level == null ? 0 : AtlasItem.quillWait(stack, level);
        if (wait > 0) {
            lines.add(SharingText.waitFor(wait).withStyle(ChatFormatting.DARK_GRAY));
        } else if (sharing.kind() != Sharing.Kind.PERSONAL) {
            lines.add(Component.translatable("item.waybook.atlas.quill_out").withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
