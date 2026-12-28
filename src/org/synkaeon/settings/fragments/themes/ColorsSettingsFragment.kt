/*
 * Copyright (C) 2024-2025 Lunaris AOSP
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.synkaeon.settings.fragments.themes

import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.SwitchPreferenceCompat
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.android.internal.logging.nano.MetricsProto.MetricsEvent
import org.json.JSONObject
import org.synkaeon.settings.preferences.CustomSeekBarPreference
import org.synkaeon.settings.preferences.colorpicker.ColorPickerPreference
import org.synkaeon.settings.utils.WallpaperAppUtils

class ColorsSettingsFragment : SettingsPreferenceFragment(), 
    Preference.OnPreferenceChangeListener {

    companion object {
        private const val KEY_USE_WALLPAPER = "use_wallpaper_colors"
        private const val KEY_SEED_COLOR = "custom_seed_color"
        private const val KEY_WALLPAPER_SEED_COLOR = "wallpaper_seed_color"
        private const val KEY_THEME_STYLE = "theme_style"
        private const val KEY_FIDELITY = "fidelity_enabled"
        private const val KEY_WALLPAPER_AND_STYLE = "wallpaper_and_style"
        private const val KEY_USE_SECONDARY_SEED = "use_secondary_seed"
        private const val KEY_SECONDARY_SEED_COLOR = "secondary_seed_color"
        private const val STYLE_CONTENT = "CONTENT"
        private const val DEFAULT_SEED_COLOR = "6750A4"
        private const val DEFAULT_SECONDARY_SEED_COLOR = "FF5500"

        // Slider key to its field in the JSON blob. Zero in a palette's own chroma
        // field makes that palette follow _chroma_boost.
        private val JSON_SLIDERS = mapOf(
            "chroma_boost" to "_chroma_boost",
            "chroma_boost_accent1" to "_chroma_accent1",
            "chroma_boost_accent2" to "_chroma_accent2",
            "chroma_boost_accent3" to "_chroma_accent3",
            "chroma_boost_neutral1" to "_chroma_neutral1",
            "chroma_boost_neutral2" to "_chroma_neutral2",
            "hue_shift" to "_hue_shift",
            "tone_shift_light" to "_tone_shift_light",
            "tone_shift_dark" to "_tone_shift_dark"
        )
    }

    private lateinit var useWallpaperColors: SwitchPreferenceCompat
    private lateinit var seedColorPref: ColorPickerPreference
    private lateinit var wallpaperSeedColorPref: Preference
    private lateinit var themeStyle: ListPreference
    private lateinit var fidelity: SwitchPreferenceCompat
    private lateinit var useSecondarySeed: SwitchPreferenceCompat
    private lateinit var secondarySeedColorPref: ColorPickerPreference

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.monet_settings)

        useWallpaperColors = findPreference(KEY_USE_WALLPAPER)!!
        seedColorPref = findPreference(KEY_SEED_COLOR)!!
        wallpaperSeedColorPref = findPreference(KEY_WALLPAPER_SEED_COLOR)!!
        themeStyle = findPreference(KEY_THEME_STYLE)!!
        fidelity = findPreference(KEY_FIDELITY)!!

        findPreference<Preference>(KEY_WALLPAPER_AND_STYLE)!!.setOnPreferenceClickListener {
            WallpaperAppUtils.open(requireContext())
            true
        }

        useWallpaperColors.onPreferenceChangeListener = this
        
        seedColorPref.onPreferenceChangeListener = this

        wallpaperSeedColorPref.setOnPreferenceClickListener {
            showWallpaperColorPickerDialog()
            true
        }
        
        themeStyle.onPreferenceChangeListener = this
        fidelity.onPreferenceChangeListener = this
        JSON_SLIDERS.keys.forEach {
            findPreference<CustomSeekBarPreference>(it)?.onPreferenceChangeListener = this
        }

        useSecondarySeed = findPreference(KEY_USE_SECONDARY_SEED)!!
        secondarySeedColorPref = findPreference(KEY_SECONDARY_SEED_COLOR)!!

        useSecondarySeed.onPreferenceChangeListener = this

        secondarySeedColorPref.onPreferenceChangeListener = this

        // Registered here so that a dialog restored with the page still reports its color.
        parentFragmentManager.setFragmentResultListener(
            WallpaperColorPickerDialogFragment.REQUEST_KEY, this
        ) { _, result ->
            applySeedColor(result.getInt(WallpaperColorPickerDialogFragment.RESULT_COLOR))
            updateSeedColor()
        }
    }

    override fun onResume() {
        super.onResume()
        // Wallpaper & style writes the same values.
        loadCurrentSettings()
        updateSeedColor()
        updateSeedColorVisibility(useWallpaperColors.isChecked)
        updateSecondarySeedColor()
        updateSecondarySeedVisibility(useSecondarySeed.isChecked)
        updateStyleAndFidelity(themeStyle.value, fidelity.isChecked)
    }

    private fun loadCurrentSettings() {
        try {
            val json = getCurrentSettings()

            // The system stores home_wallpaper or lock_wallpaper here, so anything but
            // a preset follows the wallpaper.
            val colorSource = json.optString("android.theme.customization.color_source")
            useWallpaperColors.isChecked = colorSource != "preset"

            val style = json.optString("android.theme.customization.theme_style", "TONAL_SPOT")
            themeStyle.value = style

            val fidelityValue = json.optBoolean("_fidelity_enabled", false)
            fidelity.isChecked = fidelityValue

            JSON_SLIDERS.forEach { (key, field) ->
                findPreference<CustomSeekBarPreference>(key)?.value =
                    json.optDouble(field, 0.0).toInt()
            }

            val secondarySeedHex = json.optString("_secondary_seed_color", "")
            useSecondarySeed.isChecked = secondarySeedHex.isNotEmpty()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onPreferenceChange(preference: Preference, newValue: Any): Boolean {
        when (preference.key) {
            KEY_USE_WALLPAPER -> {
                val useWallpaper = newValue as Boolean
                applyWallpaperColorsSetting(useWallpaper)
                updateSeedColor()
                updateSeedColorVisibility(useWallpaper)
                return true
            }
            KEY_THEME_STYLE -> {
                applyThemeStyle(newValue as String)
                updateStyleAndFidelity(newValue, fidelity.isChecked)
                return true
            }
            KEY_FIDELITY -> {
                applyFidelitySetting(newValue as Boolean)
                updateStyleAndFidelity(themeStyle.value, newValue)
                return true
            }
            in JSON_SLIDERS -> {
                applyJsonSlider(JSON_SLIDERS.getValue(preference.key), newValue as Int)
                return true
            }
            KEY_USE_SECONDARY_SEED -> {
                val useSecondary = newValue as Boolean
                applyUseSecondarySeedSetting(useSecondary)
                updateSecondarySeedVisibility(useSecondary)
                return true
            }
            KEY_SEED_COLOR -> {
                applySeedColor(newValue as Int)
                return true
            }
            KEY_SECONDARY_SEED_COLOR -> {
                applySecondarySeedColor(newValue as Int)
                return true
            }
        }
        return false
    }

    private fun showWallpaperColorPickerDialog() {
        try {
            val dialog = WallpaperColorPickerDialogFragment.newInstance()
            dialog.show(parentFragmentManager, WallpaperColorPickerDialogFragment.TAG)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    // Seed colors live in a JSON blob, so the prefs are non-persistent and are
    // synced from it here without triggering the change listener.
    private fun updateSeedColor() {
        // system_palette is what SystemUI actually themes from and can be written
        // without _base_seed_color (hardware defaults, Wallpaper & style), so it wins.
        seedColorPref.setColor(
            parseSeed(
                DEFAULT_SEED_COLOR,
                "android.theme.customization.system_palette",
                "_base_seed_color"
            )
        )
    }

    private fun updateSecondarySeedColor() {
        secondarySeedColorPref.setColor(
            parseSeed(DEFAULT_SECONDARY_SEED_COLOR, "_secondary_seed_color")
        )
    }

    private fun parseSeed(default: String, vararg jsonKeys: String): Int {
        val stored = try {
            val json = getCurrentSettings()
            jsonKeys.firstNotNullOfOrNull { key -> json.optString(key, "").ifEmpty { null } } ?: ""
        } catch (e: Exception) {
            ""
        }
        val hex = stored.ifEmpty { default }.removePrefix("#")
        return try {
            Color.parseColor("#$hex") or 0xFF000000.toInt()
        } catch (e: Exception) {
            Color.parseColor("#$default")
        }
    }

    // Hide the custom seed color rows unless custom colors are in use.
    private fun updateSeedColorVisibility(useWallpaper: Boolean) {
        seedColorPref.isVisible = !useWallpaper
        wallpaperSeedColorPref.isVisible = !useWallpaper
    }

    private fun updateSecondarySeedVisibility(useSecondary: Boolean) {
        secondarySeedColorPref.isVisible = useSecondary
    }

    // Color fidelity builds the palettes with the Content style, whatever style is picked.
    private fun updateStyleAndFidelity(style: String?, fidelityOn: Boolean) {
        themeStyle.isEnabled = !fidelityOn
        themeStyle.summary =
            if (fidelityOn) getString(R.string.theme_style_fidelity_info) else "%s"
        val isContent = !fidelityOn && style == STYLE_CONTENT
        fidelity.isEnabled = !isContent
        fidelity.setSummary(
            if (isContent) R.string.fidelity_content_info else R.string.fidelity_desc
        )
    }

    private fun getCurrentSettings(): JSONObject {
        return try {
            val currentJson = Settings.Secure.getString(
                activity?.contentResolver,
                Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES
            )
            JSONObject(currentJson ?: "{}")
        } catch (e: Exception) {
            JSONObject("{}")
        }
    }

    private fun applySettings(json: JSONObject) {
        try {
            json.put("_applied_timestamp", System.currentTimeMillis())
            Settings.Secure.putString(
                activity?.contentResolver,
                Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES,
                json.toString()
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun applyWallpaperColorsSetting(useWallpaper: Boolean) {
        try {
            val json = getCurrentSettings()
            if (useWallpaper) {
                json.remove("android.theme.customization.system_palette")
                json.remove("android.theme.customization.accent_color")
                json.remove("_base_seed_color")
                json.put("android.theme.customization.color_source", "home_wallpaper")
            } else {
                json.put("android.theme.customization.color_source", "preset")
                if (!json.has("_base_seed_color")) {
                    // Start from the color the wallpaper currently produces
                    // instead of a hardcoded default.
                    val hex = try {
                        String.format(
                            "%06X",
                            0xFFFFFF and requireContext().getColor(android.R.color.system_accent1_500)
                        )
                    } catch (e: Exception) {
                        "6750A4"
                    }
                    json.put("_base_seed_color", hex)
                    json.put("android.theme.customization.system_palette", hex)
                    json.put("android.theme.customization.accent_color", hex)
                }
            }
            applySettings(json)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun applySeedColor(argb: Int) {
        try {
            val json = getCurrentSettings()

            val hexColor = String.format("%06X", 0xFFFFFF and argb)

            json.put("_base_seed_color", hexColor)
            json.put("android.theme.customization.system_palette", hexColor)
            json.put("android.theme.customization.accent_color", hexColor)
            json.put("android.theme.customization.color_source", "preset")

            applySettings(json)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun applyThemeStyle(style: String) {
        try {
            val json = getCurrentSettings()
            json.put("android.theme.customization.theme_style", style)
            applySettings(json)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun applyFidelitySetting(enabled: Boolean) {
        try {
            val json = getCurrentSettings()
            json.put("_fidelity_enabled", enabled)
            applySettings(json)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun applyJsonSlider(field: String, value: Int) {
        try {
            val json = getCurrentSettings()
            json.put(field, value.toDouble())
            applySettings(json)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun applySecondarySeedColor(argb: Int) {
        try {
            val json = getCurrentSettings()

            val hexColor = String.format("%06X", 0xFFFFFF and argb)

            json.put("_secondary_seed_color", hexColor)
            applySettings(json)

            useSecondarySeed.isChecked = true
            updateSecondarySeedVisibility(true)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun applyUseSecondarySeedSetting(enabled: Boolean) {
        try {
            val json = getCurrentSettings()
            if (enabled) {
                if (json.optString("_secondary_seed_color", "").isEmpty()) {
                    json.put("_secondary_seed_color", DEFAULT_SECONDARY_SEED_COLOR)
                }
            } else {
                json.put("_secondary_seed_color", "")
            }
            applySettings(json)
            updateSecondarySeedColor()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun getMetricsCategory(): Int {
        return MetricsEvent.AEONLAB
    }
}
