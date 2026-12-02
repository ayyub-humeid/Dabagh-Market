package com.supermarket.util;

import javafx.scene.text.Font;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

public enum Theme {
    LIGHT, DARK;

    static {
        // The bundled Arabic font must be loaded before any stylesheet asks for it.
        for (String weight : List.of("Regular", "Medium", "Bold")) {
            String file = "/fonts/IBMPlexSansArabic-" + weight + ".ttf";
            try (InputStream font = Theme.class.getResourceAsStream(file)) {
                if (font == null || Font.loadFont(font, 14) == null) {
                    System.err.println("Could not load font " + file);
                }
            } catch (IOException e) {
                System.err.println("Could not load font " + file + ": " + e.getMessage());
            }
        }
    }

    public Theme other() {
        return this == LIGHT ? DARK : LIGHT;
    }

    /** Works for a scene or a dialog pane stylesheet list. */
    public void applyTo(List<String> stylesheets) {
        stylesheets.clear();
        stylesheets.add(url("app"));
        stylesheets.add(url(name().toLowerCase(java.util.Locale.ROOT)));
    }

    private static String url(String file) {
        return Theme.class.getResource("/css/" + file + ".css").toExternalForm();
    }
}
