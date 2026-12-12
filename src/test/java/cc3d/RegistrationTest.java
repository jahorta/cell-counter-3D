package cc3d;

import ij.plugin.PlugIn;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class RegistrationTest {
    @Test
    void registeredCommandLoadsWithoutAnOpenImage() throws Exception {
        try (var config = getClass().getResourceAsStream("/plugins.config")) {
            assertNotNull(config);
            String entry = new String(config.readAllBytes(), StandardCharsets.UTF_8).strip();
            assertEquals("Plugins, \"Cell Counter 3D\", " + CellCounter3D.class.getName(), entry);
            Class<?> type = Class.forName(entry.substring(entry.lastIndexOf(' ') + 1));
            PlugIn plugin = type.asSubclass(PlugIn.class).getConstructor().newInstance();
            plugin.run("");
        }
    }
}
