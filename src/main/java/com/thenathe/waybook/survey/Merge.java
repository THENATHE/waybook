package com.thenathe.waybook.survey;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.util.StringRepresentable;

/** One survey that is to be added to another. Doing it twice changes nothing, so one that was cut short simply starts again. */
record Merge(UUID from, UUID to, Kind kind) {
    static final Codec<Merge> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.STRING_CODEC.fieldOf("from").forGetter(Merge::from),
            UUIDUtil.STRING_CODEC.fieldOf("to").forGetter(Merge::to),
            Kind.CODEC.fieldOf("kind").forGetter(Merge::kind)
    ).apply(instance, Merge::new));

    enum Kind implements StringRepresentable {
        /** A quill was put in: the atlas goes to the group. */
        JOIN("join"),
        /** The quill was taken out: the group goes to the atlas. */
        LEAVE("leave"),
        /** An atlas becomes part of another. */
        COMBINE("combine"),
        /** An atlas is copied with a book. */
        COPY("copy");

        static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);
        private final String name;

        Kind(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    /** Everything but the land. */
    void addContents(Survey source, Survey target) {
        target.addMarks(source, kind == Kind.COMBINE);
        if (kind == Kind.COMBINE || kind == Kind.JOIN) {
            target.addLinks(source);
        }
        if (kind == Kind.JOIN) {
            // From now on they are the group's, which may change or delete them. They come back when the quill is taken out.
            target.save();
            source.removePublicMarksIn(target);
        }
        if (kind == Kind.COMBINE) {
            target.addPrints(source);
        }
    }
}
