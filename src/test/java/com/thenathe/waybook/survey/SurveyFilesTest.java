package com.thenathe.waybook.survey;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SurveyFilesTest {
    private static final byte[] CONTENT = {1, 2, 3};

    @TempDir
    Path folder;

    @Test
    void whatCouldNotBeSavedIsTriedAgain() throws IOException, InterruptedException {
        Path inTheWay = folder.resolve("maps");
        Files.writeString(inTheWay, "a file where the folder should be");
        Path file = inTheWay.resolve("0.0.tiles");
        try (SurveyFiles files = new SurveyFiles("Test writer", 1)) {
            files.write(file, CONTENT, true);
            Thread.sleep(300);
            assertFalse(Files.exists(file));
            assertArrayEquals(CONTENT, files.read(file));
            Files.delete(inTheWay);
        }
        try (SurveyFiles files = new SurveyFiles("Test writer", 1)) {
            assertArrayEquals(CONTENT, files.read(file));
        }
    }
}
