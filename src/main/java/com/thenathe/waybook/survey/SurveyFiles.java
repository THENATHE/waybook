package com.thenathe.waybook.survey;

import com.thenathe.waybook.Waybook;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import org.jspecify.annotations.Nullable;

/**
 * Compresses and writes files one after another on a thread of its own, so that the game never waits for it. What is still
 * waiting to be written can already be read back.
 */
public final class SurveyFiles implements AutoCloseable {
    private static final int SHUTDOWN_SECONDS = 60;
    private static final int RETRY_SECONDS = 30;
    private static final int GZIP_START = 0x1f;

    /** What is to be written, or how to make it. */
    private final Map<Path, Supplier<byte[]>> waiting = new ConcurrentHashMap<>();
    private final ScheduledExecutorService worker;
    private final int retrySeconds;

    public SurveyFiles(String threadName) {
        this(threadName, RETRY_SECONDS);
    }

    SurveyFiles(String threadName, int retrySeconds) {
        this.retrySeconds = retrySeconds;
        worker = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name(threadName).factory());
    }

    public byte @Nullable [] read(Path file) throws IOException {
        Supplier<byte[]> unwritten = waiting.get(file);
        if (unwritten != null) {
            return unwritten.get();
        }
        if (!Files.isRegularFile(file)) {
            return null;
        }
        byte[] content = Files.readAllBytes(file);
        if (content.length == 0 || content[0] != GZIP_START) {
            return content;
        }
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(content))) {
            return in.readAllBytes();
        }
    }

    /** Compressed unless it is meant to be read by people. The content must not be changed after this. */
    public void write(Path file, byte[] content, boolean compressed) {
        write(file, () -> content, compressed);
    }

    /** For content that takes a while to put together. The supplier is asked on another thread, perhaps more than once. */
    public void write(Path file, Supplier<byte[]> content, boolean compressed) {
        waiting.put(file, content);
        worker.execute(() -> writeNow(file, content, compressed));
    }

    private void writeNow(Path file, Supplier<byte[]> content, boolean compressed) {
        // A newer version may have been handed in since; then this one is out of date and that one comes next.
        if (waiting.get(file) != content) {
            return;
        }
        try {
            Files.createDirectories(file.getParent());
            Path temporary = file.resolveSibling(file.getFileName() + ".new");
            try (OutputStream plain = Files.newOutputStream(temporary); OutputStream out = compressed ? new GZIPOutputStream(plain, 8192) : plain) {
                out.write(content.get());
            }
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException failure) {
            // Perhaps the disk is full. Until it works, the content stays readable from here.
            Waybook.LOGGER.error("Couldn't save {}; trying again in {} seconds", file, retrySeconds, failure);
            tryAgainLater(file, content, compressed);
            return;
        } catch (RuntimeException failure) {
            Waybook.LOGGER.error("Couldn't save {}", file, failure);
        }
        waiting.remove(file, content);
    }

    private void tryAgainLater(Path file, Supplier<byte[]> content, boolean compressed) {
        try {
            worker.schedule(() -> writeNow(file, content, compressed), retrySeconds, TimeUnit.SECONDS);
        } catch (RejectedExecutionException closing) {
            Waybook.LOGGER.error("The world is closing, so the changes to {} are lost", file);
        }
    }

    /** Does something else on the thread that writes, after what was handed in before. */
    public void run(Runnable action) {
        worker.execute(action);
    }

    /** Puts a file that can't be read aside, so that saving doesn't overwrite it. */
    public static void putAside(Path file, Exception reason) {
        Path aside = file.resolveSibling(file.getFileName() + ".unreadable-" + System.currentTimeMillis());
        Waybook.LOGGER.error("Couldn't read {}; it is kept as {}", file, aside.getFileName(), reason);
        try {
            Files.move(file, aside);
        } catch (IOException failure) {
            Waybook.LOGGER.error("Couldn't rename {}", file, failure);
        }
    }

    @Override
    public void close() {
        worker.shutdown();
        try {
            if (!worker.awaitTermination(SHUTDOWN_SECONDS, TimeUnit.SECONDS)) {
                Waybook.LOGGER.error("Gave up waiting for {} map files to be written", waiting.size());
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
