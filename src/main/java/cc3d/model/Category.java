package cc3d.model;

import java.awt.Color;
import java.util.List;
import java.util.Objects;

/** Immutable definition. Display order and per-image observations live in MarkerStore. */
public record Category(String id, String name, Type type, Color color, boolean visible, List<Level> levels,
                       Gradient gradient) {
    public enum Type { PLAIN, INTEGER, ORDINAL, CATEGORICAL }

    /** Fixed display limits. Ordinal categories use the fraction along their ordered list. */
    public record Gradient(Color low, Color high, int minimum, int maximum) {
        public Gradient {
            Objects.requireNonNull(low);
            Objects.requireNonNull(high);
            if (minimum >= maximum) throw new IllegalArgumentException("Maximum must be greater than minimum.");
        }

        public Color at(double fraction) {
            if (fraction <= 0) return low;
            if (fraction >= 1) return high;
            return new Color(blend(low.getRed(), high.getRed(), fraction),
                    blend(low.getGreen(), high.getGreen(), fraction),
                    blend(low.getBlue(), high.getBlue(), fraction));
        }

        private static int blend(int from, int to, double fraction) {
            return (int) Math.round(from + fraction * (to - from));
        }
    }

    public record Level(int id, String label, Color color) {
        public Level(int id, String label) { this(id, label, null); }

        public Level {
            if (id < 1 || label.isBlank() || label.contains("\n") || label.contains("\r")) {
                throw new IllegalArgumentException("Enter a nonempty, single-line choice or level.");
            }
        }
    }

    public Category {
        Objects.requireNonNull(type);
        Objects.requireNonNull(color);
        if (gradient != null && type != Type.INTEGER && type != Type.ORDINAL) {
            throw new IllegalArgumentException("Only integer and ordinal categories support gradients.");
        }
        if (!id.matches("[a-zA-Z0-9_-]+") || id.matches("file|image|markers|categories")
                || name.isBlank() || name.contains("\n") || name.contains("\r")) {
            throw new IllegalArgumentException("Invalid category ID or name");
        }
        levels = List.copyOf(levels);
        if ((type == Type.ORDINAL || type == Type.CATEGORICAL) != !levels.isEmpty()) {
            throw new IllegalArgumentException("Ordinal and categorical categories require levels or choices.");
        }
        if (type == Type.CATEGORICAL && levels.stream().anyMatch(l -> l.color == null)) {
            throw new IllegalArgumentException("Each categorical choice needs a color.");
        }
        if (levels.stream().map(Level::label).distinct().count() != levels.size()) {
            throw new IllegalArgumentException("Choice and level names must be unique.");
        }
        if (levels.stream().map(Level::id).distinct().count() != levels.size()) {
            throw new IllegalArgumentException("Duplicate level ID");
        }
    }

    public Category(String id, String name, Type type, Color color) {
        this(id, name, type, color, true, List.of());
    }

    public Category(String id, String name, Type type, Color color, boolean visible, List<Level> levels) {
        this(id, name, type, color, visible, levels, null);
    }

    public boolean sameFormat(Category other) {
        if (type != other.type || levels.size() != other.levels.size()) return false;
        for (int i = 0; i < levels.size(); i++) {
            Level a = levels.get(i), b = other.levels.get(i);
            if (a.id != b.id || !a.label.equals(b.label)) return false;
        }
        return true;
    }

    public boolean accepts(int value) {
        return switch (type) {
            case PLAIN -> false;
            case INTEGER -> true;
            case ORDINAL, CATEGORICAL -> levels.stream().anyMatch(level -> level.id() == value);
        };
    }

    public Color colorFor(int value) {
        if (type == Type.CATEGORICAL) {
            for (Level level : levels) if (level.id == value) return level.color;
        } else if (gradient != null) {
            if (type == Type.INTEGER) {
                return gradient.at(((double) value - gradient.minimum) / ((double) gradient.maximum - gradient.minimum));
            }
            for (int i = 0; i < levels.size(); i++) {
                if (levels.get(i).id == value) return gradient.at((double) i / Math.max(1, levels.size() - 1));
            }
        }
        return color;
    }
}
