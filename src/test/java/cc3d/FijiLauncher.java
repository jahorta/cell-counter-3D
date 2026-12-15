package cc3d;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Run or debug with the shared Eclipse configuration in FijiLauncher.launch. */
public final class FijiLauncher {
    private FijiLauncher() {}

    public static void main(String[] args) throws Exception {
        Path fiji = Path.of(System.getProperty("fiji.dir", "C:/Fiji")).toAbsolutePath().normalize();
        if (!Files.isDirectory(fiji.resolve("jars")) || !Files.isDirectory(fiji.resolve("plugins"))) {
            throw new IllegalArgumentException("No Fiji installation at " + fiji
                    + ". Set -Dfiji.dir to the folder containing jars and plugins.");
        }
        if (!Object.class.getModule().isOpen("java.lang", FijiLauncher.class.getModule())) {
            throw new IllegalStateException("Use FijiLauncher.launch or add "
                    + "--add-opens=java.base/java.lang=ALL-UNNAMED to the VM arguments.");
        }

        for (String key : List.of("fiji.dir", "ij.dir", "imagej.dir", "plugins.dir", "scijava.app.directory")) {
            System.setProperty(key, fiji.toString());
        }
        System.setProperty("scijava.app.name", "Fiji");
        System.setProperty("scijava.app.look-and-feel", "com.formdev.flatlaf.FlatLightLaf");
        System.setProperty("scijava.context.strict", "false");
        System.setProperty("python.cachedir.skip", "true");

        // Give Fiji its own ImageJ runtime, separate from Maven's provided ij dependency.
        // Keep this loader available for the lifetime of the UI, including after main returns.
        // Locate the compiled plugin without loading a second copy in Eclipse's application loader.
        URL entry = FijiLauncher.class.getResource("/cc3d/CellCounter3D.class");
        if (entry == null || !"file".equals(entry.getProtocol())) {
            throw new IllegalStateException("Build the project in Eclipse before launching Fiji.");
        }
        var urls = new ArrayList<URL>();
        urls.add(entry.toURI().resolve("../").toURL());
        addJars(urls, fiji.resolve("jars"));
        addJars(urls, fiji.resolve("plugins"));
        var loader = new URLClassLoader(urls.toArray(URL[]::new), ClassLoader.getPlatformClassLoader());
        Thread.currentThread().setContextClassLoader(loader);

        System.out.println("Starting Fiji from " + fiji + " with Cell Counter 3D from " + urls.getFirst());
        loader.loadClass("org.scijava.launcher.ClassLauncher").getMethod("main", String[].class)
                .invoke(null, (Object) new String[]{"net.imagej.Main"});
        var plugin = loader.loadClass("cc3d.CellCounter3D");
        plugin.getMethod("run", String.class).invoke(plugin.getConstructor().newInstance(), "");
    }

    private static void addJars(List<URL> urls, Path directory) throws IOException {
        try (var files = Files.walk(directory, 2)) {
            for (Path jar : files.filter(path -> path.toString().endsWith(".jar")).sorted().toList()) {
                urls.add(jar.toUri().toURL());
            }
        }
    }
}
