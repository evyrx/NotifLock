package dev.evyrx.NotifLock;

import android.app.Activity;
import android.app.LocaleManager;
import android.content.Context;
import android.os.LocaleList;

import java.util.Locale;

/**
 * In-app language choice. The choice is stored as the system's per-app language (LocaleManager), so
 * the same setting appears in Settings > Apps > NotifLock > Language and the activity is
 * recreated by the system. A null tag means the system language.
 */
final class Language {
    private Language() {}

    /** The chosen language tag, or null for the system language. */
    static String selected(Context c) {
        LocaleList l = c.getSystemService(LocaleManager.class).getApplicationLocales();
        return l.isEmpty() ? null : l.get(0).toLanguageTag();
    }

    static void select(Activity a, String tag) {
        a.getSystemService(LocaleManager.class).setApplicationLocales(
                tag == null ? LocaleList.getEmptyLocaleList() : LocaleList.forLanguageTags(tag));
    }

    /** A language's own name with a capital first letter: "English", "Deutsch", "Italiano". */
    static String name(String tag) {
        Locale l = Locale.forLanguageTag(tag);
        String name = l.getDisplayName(l);
        return name.isEmpty() ? tag : name.substring(0, 1).toUpperCase(l) + name.substring(1);
    }
}
