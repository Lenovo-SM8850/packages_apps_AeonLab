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
import android.os.Bundle
import android.provider.Settings
import androidx.preference.ListPreference
import androidx.preference.Preference
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.android.settings.search.BaseSearchIndexProvider
import com.android.settingslib.search.SearchIndexable
import com.android.internal.logging.nano.MetricsProto.MetricsEvent

@SearchIndexable
class CutoutProgressSettingsFragment : SettingsPreferenceFragment() {

    companion object {
        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER =
            BaseSearchIndexProvider(R.xml.cutout_progress_settings)
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.cutout_progress_settings)
    }

    override fun getMetricsCategory(): Int = MetricsEvent.AEONLAB
}

private const val KEY_ENABLED = "cutout_progress_enabled"
private const val COLOR_MODE_CUSTOM = 2
private const val MUSIC_COLOR_MODE_CUSTOM = 3

private const val KEY_RING_COLOR_MODE = "cutout_progress_ring_color_mode"
private const val KEY_RING_COLOR = "cutout_progress_ring_color"
private const val KEY_MUSIC_COLOR_MODE = "cutout_progress_music_color_mode"
private const val KEY_MUSIC_CUSTOM_COLOR = "cutout_progress_music_custom_color"

/** The main page opens its subpages only while the ring is on, and so does search. */
private fun subpageIndexProvider(xmlRes: Int): BaseSearchIndexProvider =
    object : BaseSearchIndexProvider(xmlRes) {
        override fun isPageSearchEnabled(context: Context): Boolean =
            Settings.Secure.getInt(context.contentResolver, KEY_ENABLED, 0) != 0
    }

/** A color picker shown only while its list is set to [customMode]. */
class CustomColor(val modeKey: String, val colorKey: String, val customMode: Int)

/** A cutout progress subpage, whose lists are stored as integers in Settings.Secure. */
abstract class CutoutProgressPage(
    private val xmlRes: Int,
    // List keys with the value assumed while nothing is stored
    private val listDefaults: Map<String, Int>,
    private val customColor: CustomColor? = null,
) : SettingsPreferenceFragment(), Preference.OnPreferenceChangeListener {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(xmlRes)

        listDefaults.forEach { (key, default) ->
            val pref = findPreference<ListPreference>(key)!!
            val value = readSecureInt(key, default)
            pref.value = value.toString()
            pref.onPreferenceChangeListener = this
            updateColorPickerVisibility(key, value)
        }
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

    private fun readSecureInt(key: String, default: Int): Int =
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
    companion object {
        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER =
            subpageIndexProvider(R.xml.cutout_progress_content)
    }
}

@SearchIndexable
class CutoutProgressAppearanceFragment : CutoutProgressPage(
    R.xml.cutout_progress_appearance,
    mapOf(
        KEY_RING_COLOR_MODE to 0,
        "cutout_progress_finish_style" to 0,
        "cutout_progress_easing" to 0,
    ),
    CustomColor(KEY_RING_COLOR_MODE, KEY_RING_COLOR, COLOR_MODE_CUSTOM),
) {
    companion object {
        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER =
            subpageIndexProvider(R.xml.cutout_progress_appearance)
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
) {
    companion object {
        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER =
            subpageIndexProvider(R.xml.cutout_progress_text)
    }
}
