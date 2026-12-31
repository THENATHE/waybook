package com.thenathe.waybook.item;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import org.jspecify.annotations.Nullable;

/**
 * With whom an atlas shares its map, which the quill in it decides.
 *
 * @param name of the quill, as it is written on it; empty for the other kinds
 */
public record Sharing(Kind kind, String name) {
    private static final Sharing PERSONAL = new Sharing(Kind.PERSONAL, "");
    private static final Sharing PUBLIC = new Sharing(Kind.PUBLIC, "");
    private static final int LONGEST_NAME = 256;

    public static final StreamCodec<RegistryFriendlyByteBuf, Sharing> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT.map(index -> Kind.values()[Math.clamp(index, 0, Kind.values().length - 1)], Kind::ordinal), Sharing::kind,
            ByteBufCodecs.stringUtf8(LONGEST_NAME), Sharing::name,
            Sharing::new);

    public enum Kind {
        /** No quill. */
        PERSONAL,
        /** A quill without a name: everyone who has one of those. */
        PUBLIC,
        /** A quill with a name: everyone whose quill has the same. */
        NAMED
    }

    public static Sharing of(ItemStack atlas) {
        ItemStackTemplate quill = atlas.get(WaybookItems.QUILL);
        if (quill == null) {
            return PERSONAL;
        }
        Component customName = quill.get(DataComponents.CUSTOM_NAME);
        return named(customName == null ? "" : customName.getString());
    }

    static Sharing named(String name) {
        String shown = name.strip().replaceAll("\\s+", " ");
        return shown.isEmpty() ? PUBLIC : new Sharing(Kind.NAMED, shown.substring(0, Math.min(shown.length(), LONGEST_NAME / 4)));
    }

    /** The survey that everyone with this quill writes in. Capitals make no difference. */
    public @Nullable UUID group() {
        return switch (kind) {
            case PERSONAL -> null;
            case PUBLIC -> UUID.nameUUIDFromBytes("quill".getBytes(StandardCharsets.UTF_8));
            case NAMED -> UUID.nameUUIDFromBytes(("quill " + name.toLowerCase(Locale.ROOT)).getBytes(StandardCharsets.UTF_8));
        };
    }
}
