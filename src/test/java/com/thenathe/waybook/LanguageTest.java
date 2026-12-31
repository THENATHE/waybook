package com.thenathe.waybook;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class LanguageTest {
    /** Whole keys only; those that end in a dot are put together in the code. */
    private static final Pattern KEY = Pattern.compile("\"((?:waybook|item\\.waybook)\\.[a-z_.]*[a-z_])\"");

    @Test
    void everyTextIsWritten() throws IOException {
        JsonObject texts = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/waybook/lang/en_us.json"))).getAsJsonObject();
        try (Stream<Path> sources = Stream.concat(Files.walk(Path.of("src/main/java")), Files.walk(Path.of("src/client/java")))) {
            for (Path source : sources.filter(path -> path.toString().endsWith(".java")).toList()) {
                List<String> keys = KEY.matcher(Files.readString(source)).results().map(result -> result.group(1)).toList();
                keys.stream().filter(key -> !key.endsWith(".json")).forEach(key -> assertTrue(texts.has(key), key));
            }
        }
    }
}
