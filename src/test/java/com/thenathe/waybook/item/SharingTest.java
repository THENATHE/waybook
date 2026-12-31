package com.thenathe.waybook.item;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.waybook.mark.Mark;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class SharingTest {
    private static final UUID MAKER = new UUID(0, 1);
    private static final UUID OTHER = new UUID(0, 2);
    private static final Sharing PERSONAL = new Sharing(Sharing.Kind.PERSONAL, "");

    @BeforeAll
    static void loadGame() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Mark mark(Mark.Kind kind, boolean isPublic) {
        return new Mark(UUID.randomUUID(), kind, Level.OVERWORLD, 0, 0, 0, Mark.PIN_ICON, 0, "", isPublic, MAKER);
    }

    @Test
    void capitalsAndSpacesMakeNoDifference() {
        assertEquals(Sharing.named("The Crew").group(), Sharing.named("  the   CREW ").group());
        assertNotEquals(Sharing.named("The Crew").group(), Sharing.named("The Crews").group());
        assertEquals("The Crew", Sharing.named(" The  Crew").name());
    }

    @Test
    void aBlankNameIsNone() {
        assertEquals(Sharing.Kind.PUBLIC, Sharing.named("  ").kind());
        assertNotEquals(Sharing.named("").group(), Sharing.named("quill").group());
    }

    @Test
    void publicMarksBelongToTheirMakerOnlyWithoutAName() {
        Mark mark = mark(Mark.Kind.PIN, true);
        assertFalse(mark.mayBeChangedBy(OTHER, false, Sharing.named("")));
        assertTrue(mark.mayBeChangedBy(OTHER, true, Sharing.named("")), "operators may");
        assertTrue(mark.mayBeChangedBy(MAKER, false, Sharing.named("")));
        assertTrue(mark.mayBeChangedBy(OTHER, false, Sharing.named("Crew")));
        assertTrue(mark.mayBeChangedBy(OTHER, false, PERSONAL));
        assertFalse(mark.mayBeHiddenBy(OTHER, Sharing.named("Crew")), "nobody can take it for themselves");
    }

    @Test
    void theQuillRestsForTenSeconds() {
        assertEquals(0, AtlasItem.quillWait(null, 50));
        assertEquals(10, AtlasItem.quillWait(1000L, 1000));
        assertEquals(1, AtlasItem.quillWait(1000L, 1199));
        assertEquals(0, AtlasItem.quillWait(1000L, 1200));
        assertEquals(0, AtlasItem.quillWait(1000L, 5), "an atlas from an older world");
    }

    @Test
    void bannersOnlyChangeInTheWorld() {
        assertFalse(mark(Mark.Kind.BANNER, true).mayBeChangedBy(MAKER, true, PERSONAL));
    }
}
