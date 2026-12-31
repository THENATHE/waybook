package com.thenathe.waybook.client.screen;

import com.thenathe.waybook.client.ClientSettings;
import com.thenathe.waybook.item.Sharing;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Says whose map an atlas shows. */
public final class SharingText {
    private SharingText() {
    }

    public static MutableComponent nameOf(Sharing sharing) {
        return switch (sharing.kind()) {
            case PERSONAL -> Component.translatable("waybook.sharing.personal");
            case PUBLIC -> Component.translatable("waybook.sharing.public");
            case NAMED -> ClientSettings.get().showsQuillName() ? Component.translatable("waybook.sharing.named", sharing.name())
                    : Component.translatable("waybook.sharing.named_hidden");
        };
    }

    public static MutableComponent waitFor(int seconds) {
        return Component.translatable("waybook.tooltip.quill_wait", seconds);
    }

    /** @param wait how many seconds it takes until the quill can be moved */
    static Component explanationOf(Sharing sharing, boolean mayMoveQuill, int wait) {
        MutableComponent explanation = Component.translatable(switch (sharing.kind()) {
            case PERSONAL -> "waybook.tooltip.sharing_personal";
            case PUBLIC -> "waybook.tooltip.sharing_public";
            case NAMED -> "waybook.tooltip.sharing_named";
        });
        if (!mayMoveQuill) {
            return explanation;
        }
        if (wait > 0) {
            return explanation.append("\n").append(waitFor(wait));
        }
        String howTo = sharing.kind() == Sharing.Kind.PERSONAL ? "waybook.tooltip.quill_in" : "waybook.tooltip.quill_out";
        return explanation.append("\n").append(Component.translatable(howTo));
    }
}
