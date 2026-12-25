package dev.evyrx.NotifLock

import android.content.Context

/** Look and feel settings. The file and the first three keys are the ones the previous interface used. */
class Prefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("theme", Context.MODE_PRIVATE)

    fun load(): UiSettings = UiSettings(
        mode = prefs.getInt("mode", UiSettings.MODE_SYSTEM).coerceIn(0, 2),
        pureBlack = prefs.getBoolean("black", false),
        dynamic = prefs.getBoolean("dynamic", true),
        palette = prefs.getInt("palette", 0),
        customColor = prefs.getInt("custom", UiSettings.DEFAULT_CUSTOM),
        sort = prefs.getInt("sort", AppSort.NAME_ASC).coerceIn(AppSort.NAME_ASC, AppSort.UPDATED),
        showSystem = prefs.getBoolean("system", false),
    )

    fun save(s: UiSettings) {
        prefs.edit()
            .putInt("mode", s.mode)
            .putBoolean("black", s.pureBlack)
            .putBoolean("dynamic", s.dynamic)
            .putInt("palette", s.palette)
            .putInt("custom", s.customColor)
            .putInt("sort", s.sort)
            .putBoolean("system", s.showSystem)
            .apply()
    }
}
