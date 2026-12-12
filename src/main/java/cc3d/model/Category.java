package cc3d.model;

import java.awt.Color;
import java.util.List;
import java.util.Objects;

/** Immutable definition. Display order and per-image observations live in MarkerStore. */
public record Category(String id, String name, Type type, Color color, boolean visible, List<Level> levels) {
    public enum Type { PLAIN, INTEGER, ORDINAL }

    public record Level(int id, String label) {
        public Level {
            if (id < 1 || label.isBlank()) throw new IllegalArgumentException("Invalid ordinal level");
        }
    }

    public Category {
        Objects.requireNonNull(type);
        Objects.requireNonNull(color);
        if (!id.matches("[a-zA-Z0-9_-]+") || name.isBlank()) {
            throw new IllegalArgumentException("Invalid category ID or name");
        }
        levels = List.copyOf(levels);
        if ((type == Type.ORDINAL) != !levels.isEmpty()) {
            throw new IllegalArgumentException("Only ordinal categories require levels");
        }
        if (levels.stream().map(Level::id).distinct().count() != levels.size()) {
            throw new IllegalArgumentException("Duplicate level ID");
        }
    }

    public Category(String id, String name, Type type, Color color) {
        this(id, name, type, color, true, List.of());
    }

    public boolean accepts(int value) {
        return switch (type) {
            case PLAIN -> false;
            case INTEGER -> true;
            case ORDINAL -> levels.stream().anyMatch(level -> level.id() == value);
        };
    }
}
