/*
 * Copyright (C) 2024-2026 Lunaris AOSP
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

package org.synkaeon.settings.fragments.statusbar

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.view.View
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.TwoStatePreference
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.android.settings.search.BaseSearchIndexProvider
import com.android.settingslib.search.SearchIndexable
import com.android.internal.logging.nano.MetricsProto.MetricsEvent
import org.synkaeon.settings.fragments.TilePageFragment
import org.synkaeon.settings.preferences.CustomSeekBarPreference
import org.synkaeon.settings.preferences.colorpicker.ColorPickerPreference
import org.synkaeon.settings.utils.PreferenceUtils

@SearchIndexable
class CutoutProgressSettingsFragment : TilePageFragment() {

    companion object {
        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER =
            BaseSearchIndexProvider(R.xml.cutout_progress_settings)
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.cutout_progress_settings)
    }

    override fun onResume() {
        super.onResume()
        // The labels and the badge fade with the ring.
        val visible = Settings.Secure.getInt(
            requireContext().contentResolver, KEY_OPACITY, 90
        ) != 0
        findPreference<Preference>(KEY_PAGE_TEXT)!!.apply {
            isEnabled = visible
            summary =
                if (visible) null else getString(R.string.cutout_progress_opacity_required_summary)
        }
    }

    override fun getMetricsCategory(): Int = MetricsEvent.AEONLAB
}

private const val KEY_ENABLED = "cutout_progress_enabled"
private const val KEY_PAGE_TEXT = "cutout_progress_page_text"
private const val KEY_OPACITY = "cutout_progress_opacity"
private const val COLOR_MODE_CUSTOM = 2
private const val MUSIC_COLOR_MODE_CUSTOM = 3

private const val KEY_RING_COLOR_MODE = "cutout_progress_ring_color_mode"
private const val KEY_RING_COLOR = "cutout_progress_ring_color"
private const val KEY_FINISH_STYLE = "cutout_progress_finish_style"
private const val KEY_FINISH_HOLD = "cutout_progress_finish_hold_ms"
private const val KEY_FINISH_EXIT = "cutout_progress_finish_exit_ms"
private const val KEY_FINISH_FLASH = "cutout_progress_finish_use_flash"
private const val KEY_FINISH_FLASH_COLOR = "cutout_progress_finish_flash_color"
private const val KEY_FINISH_PULSE = "cutout_progress_completion_pulse"
private const val FINISH_STYLE_POP = 0
private const val FINISH_STYLE_SNAP = 2

private const val KEY_BATTERY_INDICATOR = "cutout_progress_battery_indicator_enabled"
private const val KEY_CHARGING_RING = "cutout_progress_charging_ring_enabled"
private const val KEY_MUSIC = "cutout_progress_music_enabled"
private const val KEY_MUSIC_COLOR_MODE = "cutout_progress_music_color_mode"
private const val KEY_MUSIC_CUSTOM_COLOR = "cutout_progress_music_custom_color"

/**
 * The main page opens its subpages only while the ring is on, and so does search. Search also
 * skips [hiddenKeys], the rows that the page hides.
 */
private fun subpageIndexProvider(
    xmlRes: Int,
    hiddenKeys: (Context) -> List<String> = { emptyList() },
): BaseSearchIndexProvider =
    object : BaseSearchIndexProvider(xmlRes) {
        override fun isPageSearchEnabled(context: Context): Boolean =
            Settings.Secure.getInt(context.contentResolver, KEY_ENABLED, 0) != 0

        override fun getNonIndexableKeys(context: Context): MutableList<String> =
            super.getNonIndexableKeys(context).apply { addAll(hiddenKeys(context)) }
    }

/** A color picker shown only while its list is set to [customMode]. */
class CustomColor(val modeKey: String, val colorKey: String, val customMode: Int)

/** A cutout progress subpage, whose lists are stored as integers in Settings.Secure. */
abstract class CutoutProgressPage(
    private val xmlRes: Int,
    // List keys with the value assumed while nothing is stored
    private val listDefaults: Map<String, Int>,
    private val customColor: CustomColor? = null,
    private val showPreview: Boolean = false,
) : SettingsPreferenceFragment(), Preference.OnPreferenceChangeListener {

    private var preview: CutoutProgressPreviewView? = null

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(xmlRes)

        listDefaults.forEach { (key, default) ->
            val pref = findPreference<ListPreference>(key)!!
            val value = readSecureInt(key, default)
            pref.value = value.toString()
            pref.onPreferenceChangeListener = this
            updateColorPickerVisibility(key, value)
        }

        if (showPreview) {
            PreferenceUtils.getAllPreferences(preferenceScreen)
                .filterIsInstance<CustomSeekBarPreference>()
                .forEach { pref ->
                    pref.setOnDragListener({ value -> preview?.preview(pref.key, value) }) {
                        preview?.applySettings()
                    }
                }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (showPreview) {
            preview = setPinnedHeaderView(R.layout.cutout_progress_preview_pinned)
                .findViewById(R.id.cutout_progress_preview)
        }
    }

    override fun onDestroyView() {
        preview = null
        super.onDestroyView()
    }

    override fun onPreferenceChange(preference: Preference, newValue: Any): Boolean {
        val intValue = (newValue as? String)?.toIntOrNull() ?: return false

        writeSecureInt(preference.key, intValue)
        updateColorPickerVisibility(preference.key, intValue)
        return true
    }

    private fun updateColorPickerVisibility(key: String, mode: Int) {
        val color = customColor?.takeIf { it.modeKey == key } ?: return
        findPreference<Preference>(color.colorKey)!!.isVisible = mode == color.customMode
    }

    protected fun readSecureInt(key: String, default: Int): Int =
        Settings.Secure.getInt(requireContext().contentResolver, key, default)

    private fun writeSecureInt(key: String, value: Int) {
        Settings.Secure.putInt(requireContext().contentResolver, key, value)
    }

    override fun getMetricsCategory(): Int = MetricsEvent.AEONLAB
}

@SearchIndexable
class CutoutProgressContentFragment : CutoutProgressPage(
    R.xml.cutout_progress_content,
    mapOf(KEY_MUSIC_COLOR_MODE to 0),
    CustomColor(KEY_MUSIC_COLOR_MODE, KEY_MUSIC_CUSTOM_COLOR, MUSIC_COLOR_MODE_CUSTOM),
) {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        super.onCreatePreferences(savedInstanceState, rootKey)
        findPreference<Preference>(KEY_BATTERY_INDICATOR)!!.setOnPreferenceChangeListener { _, on ->
            updateMusicRing(batteryIndicator = on as Boolean)
            true
        }
        findPreference<Preference>(KEY_CHARGING_RING)!!.setOnPreferenceChangeListener { _, on ->
            updateMusicRing(chargingRing = on as Boolean)
            true
        }
        findPreference<Preference>(KEY_MUSIC)!!.setOnPreferenceChangeListener { _, on ->
            updateMusicRing(musicRing = on as Boolean)
            true
        }
        updateMusicRing()
    }

    // The two battery rings together are always shown, and both come before the music ring.
    // A music ring that is on still follows playback, so it can always be turned off.
    private fun updateMusicRing(
        batteryIndicator: Boolean = readSecureInt(KEY_BATTERY_INDICATOR, 0) != 0,
        chargingRing: Boolean = readSecureInt(KEY_CHARGING_RING, 1) != 0,
        musicRing: Boolean = findPreference<TwoStatePreference>(KEY_MUSIC)!!.isChecked,
    ) {
        val usable = musicRing || !(batteryIndicator && chargingRing)
        findPreference<Preference>(KEY_MUSIC)!!.apply {
            isEnabled = usable
            setSummary(
                if (usable) R.string.cutout_progress_music_summary
                else R.string.cutout_progress_music_covered_summary
            )
        }
    }

    companion object {
        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER =
            subpageIndexProvider(R.xml.cutout_progress_content) { context ->
                val mode = Settings.Secure.getInt(
                    context.contentResolver, KEY_MUSIC_COLOR_MODE, 0
                )
                if (mode == MUSIC_COLOR_MODE_CUSTOM) emptyList()
                else listOf(KEY_MUSIC_CUSTOM_COLOR)
            }
    }
}

@SearchIndexable
class CutoutProgressAppearanceFragment : CutoutProgressPage(
    R.xml.cutout_progress_appearance,
    mapOf(
        KEY_RING_COLOR_MODE to 0,
        KEY_FINISH_STYLE to FINISH_STYLE_POP,
        "cutout_progress_easing" to 0,
    ),
    CustomColor(KEY_RING_COLOR_MODE, KEY_RING_COLOR, COLOR_MODE_CUSTOM),
    showPreview = true,
) {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        super.onCreatePreferences(savedInstanceState, rootKey)
        findPreference<Preference>(KEY_FINISH_FLASH)!!.setOnPreferenceChangeListener { _, on ->
            updateFinishPrefs(flash = on as Boolean)
            true
        }
        updateFinishPrefs()
    }

    override fun onPreferenceChange(preference: Preference, newValue: Any): Boolean =
        super.onPreferenceChange(preference, newValue).also { updateFinishPrefs() }

    private fun updateFinishPrefs(flash: Boolean = readSecureInt(KEY_FINISH_FLASH, 1) != 0) {
        val style = readSecureInt(KEY_FINISH_STYLE, FINISH_STYLE_POP)
        for (key in FINISH_ANIMATION_KEYS) {
            findPreference<Preference>(key)!!.isVisible = style != FINISH_STYLE_SNAP
        }
        // The segmented style lights its segments in the flash color even without the flash.
        val colorUsed = flash || style != FINISH_STYLE_POP
        findPreference<ColorPickerPreference>(KEY_FINISH_FLASH_COLOR)!!.apply {
            isEnabled = colorUsed
            if (colorUsed) {
                setColor(readSecureInt(KEY_FINISH_FLASH_COLOR, Color.WHITE))
            } else {
                setSummary(R.string.cutout_progress_finish_flash_required_summary)
            }
        }
    }

    companion object {
        private val FINISH_ANIMATION_KEYS = listOf(
            KEY_FINISH_HOLD, KEY_FINISH_EXIT, KEY_FINISH_FLASH, KEY_FINISH_FLASH_COLOR,
            KEY_FINISH_PULSE,
        )

        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER =
            subpageIndexProvider(R.xml.cutout_progress_appearance) { context ->
                val resolver = context.contentResolver
                val mode = Settings.Secure.getInt(resolver, KEY_RING_COLOR_MODE, 0)
                val style = Settings.Secure.getInt(resolver, KEY_FINISH_STYLE, FINISH_STYLE_POP)
                buildList {
                    if (mode != COLOR_MODE_CUSTOM) add(KEY_RING_COLOR)
                    if (style == FINISH_STYLE_SNAP) addAll(FINISH_ANIMATION_KEYS)
                }
            }
    }
}

@SearchIndexable
class CutoutProgressTextFragment : CutoutProgressPage(
    R.xml.cutout_progress_text,
    mapOf(
        "cutout_progress_percent_position" to 0,
        "cutout_progress_filename_position" to 4,
        "cutout_progress_filename_truncate" to 0,
    ),
    showPreview = true,
) {
    companion object {
        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER =
            subpageIndexProvider(R.xml.cutout_progress_text)
    }
}
