package com.thenathe.waybook.network;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.waybook.item.Sharing;
import com.thenathe.waybook.mark.Mark;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class RequestsTest {
    private static final UUID MAKER = new UUID(0, 1);
    private static final UUID OTHER = new UUID(0, 2);
    private static final Sharing PUBLIC = new Sharing(Sharing.Kind.PUBLIC, "");
    private static final Sharing NAMED = new Sharing(Sharing.Kind.NAMED, "Crew");

    @BeforeAll
    static void loadGame() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Mark mark(UUID id, boolean isPublic) {
        return new Mark(id, Mark.Kind.PIN, Level.OVERWORLD, 0, 0, 0, Mark.PIN_ICON, 0, "", isPublic, MAKER);
    }

    @Test
    void aCopyThatAnAtlasKeptIsNoWayAroundTheGroupsMark() {
        UUID id = UUID.randomUUID();
        Mark inGroup = mark(id, true);
        Mark keptAndHidden = mark(id, false);
        assertFalse(Requests.mayChange(keptAndHidden, inGroup, OTHER, false, PUBLIC));
        assertTrue(Requests.mayChange(keptAndHidden, inGroup, MAKER, false, PUBLIC));
        assertTrue(Requests.mayChange(keptAndHidden, inGroup, OTHER, true, PUBLIC), "an operator may");
        assertTrue(Requests.mayChange(keptAndHidden, inGroup, OTHER, false, NAMED), "a named quill trusts everyone who has it");
    }

    @Test
    void newAndPrivateMarksCanAlwaysBeChanged() {
        assertTrue(Requests.mayChange(null, null, OTHER, false, PUBLIC));
        assertTrue(Requests.mayChange(mark(UUID.randomUUID(), false), null, OTHER, false, PUBLIC));
    }
}
