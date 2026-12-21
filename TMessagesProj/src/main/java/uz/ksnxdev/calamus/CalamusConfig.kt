package uz.ksnxdev.calamus

import android.app.Activity
import android.content.SharedPreferences
import org.telegram.messenger.ApplicationLoader
import uz.unnarsx.cherrygram.preferences.boolean
import uz.unnarsx.cherrygram.preferences.int

object CalamusConfig {
    private val prefs: SharedPreferences =
        ApplicationLoader.applicationContext.getSharedPreferences("calamus_config", Activity.MODE_PRIVATE)

    var useSystemColor by prefs.boolean("use_system_color", true)
    var appColor by prefs.int("app_color", 0xff677e6d.toInt())
    var switchCheckmarks by prefs.boolean("switch_checkmarks", false)
    var material3 by prefs.boolean("material3", true)
    val liquidGlass: Boolean
        get() = !material3
    var translucentElements by prefs.boolean("translucent_elements", true)

    private var materialNavigationScale by prefs.int("material_navigation_scale", 100)
    private var glassNavigationScale by prefs.int("glass_navigation_scale", 100)
    private var storedGlassBubbleScale by prefs.int("glass_bubble_scale", 110)

    var navigationScale: Int
        get() = (if (material3) materialNavigationScale else glassNavigationScale).coerceIn(85, 125)
        set(value) {
            if (material3) materialNavigationScale = value.coerceIn(85, 125)
            else glassNavigationScale = value.coerceIn(85, 125)
        }

    var glassBubbleScale: Int
        get() = storedGlassBubbleScale.coerceIn(100, 140)
        set(value) { storedGlassBubbleScale = value.coerceIn(100, 140) }
}
