package cc3d;

import cc3d.model.Category;
import cc3d.model.Combinations.Settings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.stream.Collectors;

final class AnnotationText {
    private AnnotationText() {}
    private static final String HEADER = "[file]\nformat=1\nplugin=0.0.1-SNAPSHOT";

    static void save(Path path, Session session) throws IOException {
        write(path, snapshot(session));
    }

    static void write(Path path, String text) throws IOException {
        Path temp = Files.createTempFile(path.toAbsolutePath().getParent(), ".cc3d-", ".tmp");
        try {
            Files.writeString(temp, text);
            try {
                Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException unavailable) {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    static String snapshot(Session s) {
        var store = s.store;
        var out = new StringBuilder(HEADER).append("\n\n[image]\nname=");
        int[] d = s.dimensions;
        out.append(s.title.replace('\n', ' ').replace('\r', ' '))
                .append("\nx=").append(d[0]).append("\ny=").append(d[1])
                .append("\nz=").append(d[3]).append("\nc=").append(d[2]).append("\nt=").append(d[4]);
        definitions(out, store.categories());
        out.append("\n\n[markers]\n");
        int key = 0;
        for (var m : store.inCreationOrder()) {
            out.append(++key).append('=').append(m.x()).append(',').append(m.y()).append(',').append(m.z());
            for (var c : store.categories()) {
                if (!store.assigned(m.id(), c.id())) continue;
                out.append(',').append(c.id());
                store.value(m.id(), c.id()).ifPresent(n -> out.append(':').append(n));
            }
            out.append('\n');
        }
        return out.toString();
    }

    static String template(List<Category> categories) {
        return template(categories, Settings.EMPTY);
    }

    static String template(List<Category> categories, Settings settings) {
        settings.validate(categories);
        var out = new StringBuilder(HEADER);
        definitions(out, categories);
        if (!settings.equals(Settings.EMPTY)) {
            out.append("\n\n[combination.settings]\nsplit=")
                    .append(categories.stream().map(Category::id).filter(settings.split()::contains)
                            .collect(Collectors.joining(",")))
                    .append("\nrules=").append(settings.rules().size());
            int number = 0;
            for (var rule : settings.rules()) {
                out.append("\n\n[combination.").append(++number).append("]\nname=").append(rule.name());
                for (var c : categories) {
                    var test = rule.conditions().get(c.id());
                    if (test == null) continue;
                    out.append("\non.").append(c.id()).append('=').append(test.op().name());
                    if (test.first() != null) out.append(',').append(test.first());
                    if (test.last() != null) out.append(',').append(test.last());
                }
            }
        }
        return out.append('\n').toString();
    }

    private static void definitions(StringBuilder out, List<Category> categories) {
        out.append("\n\n[categories]\norder=")
                .append(categories.stream().map(Category::id).collect(Collectors.joining(",")));
        for (var c : categories) {
            out.append("\n\n[").append(c.id()).append("]\nname=").append(c.name())
                    .append("\ntype=").append(c.type().name().toLowerCase(java.util.Locale.ROOT))
                    .append("\ncolor=").append("%06X".formatted(c.color().getRGB() & 0xffffff))
                    .append("\nvisible=").append(c.visible());
            if (c.gradient() != null) {
                var gradient = c.gradient();
                out.append("\ngradientLow=").append("%06X".formatted(gradient.low().getRGB() & 0xffffff))
                        .append("\ngradientHigh=").append("%06X".formatted(gradient.high().getRGB() & 0xffffff));
                if (c.type() == Category.Type.INTEGER) {
                    out.append("\ngradientMin=").append(gradient.minimum())
                            .append("\ngradientMax=").append(gradient.maximum());
                }
            }
            for (var level : c.levels()) {
                out.append("\nlevel").append(level.id()).append('=').append(level.label());
                if (c.type() == Category.Type.CATEGORICAL) {
                    out.append("\ncolor").append(level.id()).append('=')
                            .append("%06X".formatted(level.color().getRGB() & 0xffffff));
                }
            }
        }
    }
}
