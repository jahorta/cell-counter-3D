package cc3d;

import java.awt.EventQueue;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Serialize recovery writes and retirement so a late write cannot resurrect a saved session. */
final class Recovery implements AutoCloseable {
    private final Path directory;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().daemon().name("CC3D recovery").factory());
    private final Map<Session, Path> active = new HashMap<>();
    private final Consumer<String> error;

    Recovery(Path directory, Consumer<String> error) {
        this.directory = directory.toAbsolutePath().normalize();
        this.error = error;
    }

    record Copy(Path path, long time) {
        @Override public String toString() {
            return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())
                    .format(java.time.Instant.ofEpochMilli(time)) + "   " + path.getFileName().toString().substring(37, 45);
        }
    }

    private static String prefix(Session s) {
        String identity = s.title + "\n" + Arrays.toString(s.dimensions);
        return UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8)) + "-";
    }

    boolean managed(Path path) {
        return path.toAbsolutePath().normalize().startsWith(directory);
    }

    private void failed(IOException exception) {
        EventQueue.invokeLater(() -> error.accept("Recovery failed: " + exception.getMessage()));
    }

    Future<?> capture(Session s) {
        if (!s.dirty) return CompletableFuture.completedFuture(null);
        String snapshot = AnnotationText.snapshot(s);
        Path path = active.computeIfAbsent(s, key -> directory.resolve(prefix(key) + UUID.randomUUID() + ".cc3dini"));
        return worker.submit(() -> {
            try {
                Files.createDirectories(directory);
                AnnotationText.write(path, snapshot);
            } catch (IOException ex) {
                failed(ex);
            }
        });
    }

    Future<?> retire(Session s) {
        Path path = active.remove(s);
        if (path == null) return CompletableFuture.completedFuture(null);
        return worker.submit(() -> {
            try {
                Files.deleteIfExists(path);
            } catch (IOException ex) {
                failed(ex);
            }
        });
    }

    void resume(Session s, Copy copy) {
        if (!managed(copy.path()) || active.containsValue(copy.path())) throw new IllegalArgumentException("Invalid recovery copy.");
        active.put(s, copy.path());
    }

    void find(Session s, Consumer<List<Copy>> callback) {
        String prefix = prefix(s);
        worker.execute(() -> {
            try {
                List<Copy> found = scan(prefix);
                EventQueue.invokeLater(() -> {
                    if (!worker.isShutdown()) callback.accept(found.stream()
                            .filter(c -> !active.containsValue(c.path())).toList());
                });
            } catch (IOException ex) {
                failed(ex);
            }
        });
    }

    List<Copy> scan(Session s) throws IOException { return scan(prefix(s)); }

    private List<Copy> scan(String prefix) throws IOException {
        if (!Files.isDirectory(directory)) return List.of();
        List<Copy> found = new ArrayList<>();
        try (var paths = Files.newDirectoryStream(directory, prefix + "*.cc3dini")) {
            for (Path path : paths) {
                if (path.getFileName().toString().length() != prefix.length() + 36 + ".cc3dini".length()
                        || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) continue;
                found.add(new Copy(path, Files.getLastModifiedTime(path).toMillis()));
            }
        }
        found.sort(Comparator.comparingLong(Copy::time).reversed());
        return found;
    }

    @Override public void close() {
        worker.shutdown();
    }
}
