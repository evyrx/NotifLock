package dev.evyrx.NotifLock;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;

/**
 * The app's colors, as Material 3 roles.
 *
 * Mode: follow the system, always light or always dark. Dark can be pure black.
 * Colors: Material You (system_accent and system_neutral palettes, from the wallpaper) or, with
 * Material You off, a palette built from one seed color: a preset or a custom hue.
 *
 * Views are built in code, so they read the roles below when they are created. A change of
 * theme recreates the activity.
 */
final class Theme {
    private Theme() {}

    static final int MODE_SYSTEM = 0, MODE_LIGHT = 1, MODE_DARK = 2;

    /** Seed colors offered when Material You is off; the first is the default. */
    static final int[] PRESET_SEEDS = {
            0xFF2E7D6B, 0xFF3B6FD4, 0xFF7B57D6, 0xFFC2417A, 0xFFD9822B, 0xFF5E8C31};

    private static final String PREFS = "theme";

    // Roles of the palette in use; set by apply() before the views are built.
    static int primary, onPrimary, primaryContainer, onPrimaryContainer;
    static int secondaryContainer, onSecondaryContainer;
    static int surface, surfaceContainer, surfaceContainerHigh;
    static int onSurface, onSurfaceVariant, outline;
    static int error, errorContainer, onErrorContainer;
    static boolean dark;

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static int mode(Context c) {
        return prefs(c).getInt("mode", MODE_SYSTEM);
    }

    static boolean pureBlack(Context c) {
        return prefs(c).getBoolean("black", false);
    }

    static boolean dynamic(Context c) {
        return prefs(c).getBoolean("dynamic", true);
    }

    static int seed(Context c) {
        return prefs(c).getInt("seed", PRESET_SEEDS[0]);
    }

    /** Called before super.onCreate: picks the system theme (dialogs, text cursors) and the palette. */
    static void apply(Activity a) {
        int mode = mode(a);
        if (mode == MODE_LIGHT) {
            a.setTheme(R.style.AppThemeLight);
        } else if (mode == MODE_DARK) {
            a.setTheme(R.style.AppThemeDark);
        } else {
            a.setTheme(R.style.AppTheme);
        }
        if (mode == MODE_SYSTEM) {
            int night = a.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            dark = night == Configuration.UI_MODE_NIGHT_YES;
        } else {
            dark = mode == MODE_DARK;
        }
        if (dynamic(a)) {
            systemPalette(a);
        } else {
            seedPalette(seed(a));
        }
        statusColors();
        if (dark && pureBlack(a)) {
            surface = 0xFF000000;
            surfaceContainer = 0xFF111111;
            surfaceContainerHigh = 0xFF1D1D1D;
        }
    }

    private static void statusColors() {
        if (dark) {
            error = 0xFFF2B8B5;
            errorContainer = 0xFF8C1D18;
            onErrorContainer = 0xFFF9DEDC;
        } else {
            error = 0xFFB3261E;
            errorContainer = 0xFFF9DEDC;
            onErrorContainer = 0xFF410E0B;
        }
    }

    /** Material You roles from the wallpaper palettes (Android 12+; this app needs 14). */
    private static void systemPalette(Context c) {
        if (dark) {
            primary = c.getColor(android.R.color.system_accent1_200);
            onPrimary = c.getColor(android.R.color.system_accent1_800);
            primaryContainer = c.getColor(android.R.color.system_accent1_700);
            onPrimaryContainer = c.getColor(android.R.color.system_accent1_100);
            secondaryContainer = c.getColor(android.R.color.system_accent2_700);
            onSecondaryContainer = c.getColor(android.R.color.system_accent2_100);
            surface = c.getColor(android.R.color.system_neutral1_900);
            surfaceContainer = c.getColor(android.R.color.system_neutral1_800);
            surfaceContainerHigh = c.getColor(android.R.color.system_neutral1_700);
            onSurface = c.getColor(android.R.color.system_neutral1_100);
            onSurfaceVariant = c.getColor(android.R.color.system_neutral2_200);
            outline = c.getColor(android.R.color.system_neutral2_400);
        } else {
            primary = c.getColor(android.R.color.system_accent1_600);
            onPrimary = c.getColor(android.R.color.system_accent1_0);
            primaryContainer = c.getColor(android.R.color.system_accent1_100);
            onPrimaryContainer = c.getColor(android.R.color.system_accent1_900);
            secondaryContainer = c.getColor(android.R.color.system_accent2_100);
            onSecondaryContainer = c.getColor(android.R.color.system_accent2_900);
            surface = c.getColor(android.R.color.system_neutral1_10);
            surfaceContainer = c.getColor(android.R.color.system_neutral1_50);
            surfaceContainerHigh = c.getColor(android.R.color.system_neutral1_100);
            onSurface = c.getColor(android.R.color.system_neutral1_900);
            onSurfaceVariant = c.getColor(android.R.color.system_neutral2_700);
            outline = c.getColor(android.R.color.system_neutral2_500);
        }
    }

    /** Roles from one seed color: its hue, with fixed saturation and lightness per role. */
    private static void seedPalette(int seed) {
        float[] hsv = new float[3];
        Color.colorToHSV(seed, hsv);
        float h = hsv[0];
        if (dark) {
            primary = hsl(h, 0.55f, 0.72f);
            onPrimary = hsl(h, 0.60f, 0.15f);
            primaryContainer = hsl(h, 0.45f, 0.26f);
            onPrimaryContainer = hsl(h, 0.60f, 0.88f);
            secondaryContainer = hsl(h, 0.20f, 0.27f);
            onSecondaryContainer = hsl(h, 0.25f, 0.88f);
            surface = hsl(h, 0.10f, 0.08f);
            surfaceContainer = hsl(h, 0.10f, 0.12f);
            surfaceContainerHigh = hsl(h, 0.10f, 0.17f);
            onSurface = hsl(h, 0.08f, 0.90f);
            onSurfaceVariant = hsl(h, 0.08f, 0.75f);
            outline = hsl(h, 0.06f, 0.55f);
        } else {
            primary = hsl(h, 0.50f, 0.36f);
            onPrimary = 0xFFFFFFFF;
            primaryContainer = hsl(h, 0.60f, 0.90f);
            onPrimaryContainer = hsl(h, 0.60f, 0.14f);
            secondaryContainer = hsl(h, 0.25f, 0.89f);
            onSecondaryContainer = hsl(h, 0.30f, 0.14f);
            surface = hsl(h, 0.12f, 0.98f);
            surfaceContainer = hsl(h, 0.14f, 0.94f);
            surfaceContainerHigh = hsl(h, 0.14f, 0.90f);
            onSurface = hsl(h, 0.10f, 0.10f);
            onSurfaceVariant = hsl(h, 0.10f, 0.30f);
            outline = hsl(h, 0.08f, 0.50f);
        }
    }

    /** Hue 0-360, saturation and lightness 0-1. */
    static int hsl(float h, float s, float l) {
        float c = (1f - Math.abs(2f * l - 1f)) * s;
        float x = c * (1f - Math.abs((h / 60f) % 2f - 1f));
        float m = l - c / 2f;
        float r, g, b;
        if (h < 60) { r = c; g = x; b = 0; }
        else if (h < 120) { r = x; g = c; b = 0; }
        else if (h < 180) { r = 0; g = c; b = x; }
        else if (h < 240) { r = 0; g = x; b = c; }
        else if (h < 300) { r = x; g = 0; b = c; }
        else { r = c; g = 0; b = x; }
        return Color.rgb(Math.round((r + m) * 255f), Math.round((g + m) * 255f),
                Math.round((b + m) * 255f));
    }

    /** The color with its alpha replaced (0-255). */
    static int alpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    /** Mix of two colors: ratio 0 gives a, 1 gives b. */
    static int mix(int a, int b, float ratio) {
        float k = 1f - ratio;
        return Color.argb(255,
                Math.round(Color.red(a) * k + Color.red(b) * ratio),
                Math.round(Color.green(a) * k + Color.green(b) * ratio),
                Math.round(Color.blue(a) * k + Color.blue(b) * ratio));
    }

    static boolean isLight(int color) {
        return Color.luminance(color) > 0.5f;
    }
}
