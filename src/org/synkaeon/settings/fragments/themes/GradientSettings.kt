/*
 * SPDX-FileCopyrightText: crDroid Android Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.fragments.themes

import android.content.ContentResolver
import android.content.Context
import android.os.Bundle
import android.os.UserHandle
import android.provider.Settings
import androidx.preference.Preference
import androidx.preference.Preference.OnPreferenceChangeListener
import androidx.preference.PreferenceCategory
import androidx.preference.TwoStatePreference
import com.android.internal.logging.nano.MetricsProto
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.android.settings.search.BaseSearchIndexProvider
import org.synkaeon.settings.preferences.SystemSettingListPreference
import org.synkaeon.settings.preferences.colorpicker.SystemSettingColorPickerPreference

class GradientSettings : SettingsPreferenceFragment() {

    private lateinit var colorModePref: SystemSettingListPreference
    private lateinit var startColorPref: SystemSettingColorPickerPreference
    private lateinit var endColorPref: SystemSettingColorPickerPreference

    private lateinit var elementPrefs: List<TwoStatePreference>

    private val resolver: ContentResolver
        get() = requireContext().contentResolver

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        addPreferencesFromResource(R.xml.gradient_settings)

        colorModePref = findPreference(KEY_CUSTOM_GRADIENT_COLOR_MODE)!!
        startColorPref = findPreference(KEY_CUSTOM_GRADIENT_START_COLOR)!!
        endColorPref = findPreference(KEY_CUSTOM_GRADIENT_END_COLOR)!!

        colorModePref.onPreferenceChangeListener = OnPreferenceChangeListener { _, newValue ->
            val enabled = (newValue as? String)?.toIntOrNull() == 1
            updateCustomColorPrefs(enabled)
            true
        }

        elementPrefs = ELEMENT_KEYS.map { findPreference<TwoStatePreference>(it)!! }
        elementPrefs.forEach {
            it.onPreferenceChangeListener = OnPreferenceChangeListener { pref, newValue ->
                updateColorsState(pref, newValue as Boolean)
                true
            }
        }

        syncCustomColorPrefsFromSetting()
    }

    override fun onResume() {
        super.onResume()
        syncCustomColorPrefsFromSetting()
        // The modular panels have tiles of their own, which take no gradient.
        findPreference<Preference>(Settings.System.QS_TILE_GRADIENT)!!.isVisible =
            !ShadeLook.hasModularPanel(requireContext())
        updateColorsState()
    }

    /** The colors are shared by the elements. [changed] is not stored yet and gets [newValue]. */
    private fun updateColorsState(changed: Preference? = null, newValue: Boolean = false) {
        val isUsed = elementPrefs.any {
            it.isVisible && (if (it === changed) newValue else it.isChecked)
        }
        findPreference<PreferenceCategory>(KEY_GRADIENT_COLORS)!!.isEnabled = isUsed
        colorModePref.summary =
            if (isUsed) "%s" else getString(R.string.custom_gradient_needs_element)
        findPreference<Preference>(Settings.System.CUSTOM_GRADIENT_ANGLE)!!.summary = getString(
            if (isUsed) R.string.custom_gradient_angle_summary
            else R.string.custom_gradient_needs_element
        )
    }

    private fun syncCustomColorPrefsFromSetting() {
        val mode = Settings.System.getIntForUser(
            resolver, Settings.System.CUSTOM_GRADIENT_COLOR_MODE, 0,
            UserHandle.USER_CURRENT
        )
        updateCustomColorPrefs(mode == 1)
        syncCustomColor(startColorPref, com.android.internal.R.color.materialColorPrimary)
        syncCustomColor(endColorPref, com.android.internal.R.color.materialColorSecondary)
    }

    // SystemUI draws the accent color for a color that was not picked, which it reads as 0.
    private fun syncCustomColor(pref: SystemSettingColorPickerPreference, accentRes: Int) {
        val accent = requireContext().getColor(accentRes)
        pref.setDefaultValue(accent)
        val picked = Settings.System.getIntForUser(
            resolver, pref.key, 0, UserHandle.USER_CURRENT
        )
        if (picked == 0) pref.setColor(accent)
    }

    // Hide (rather than disable) the custom colors unless custom mode is active.
    private fun updateCustomColorPrefs(enabled: Boolean) {
        startColorPref.isVisible = enabled
        endColorPref.isVisible = enabled
    }

    override fun getMetricsCategory(): Int {
        return MetricsProto.MetricsEvent.AEONLAB
    }

    companion object {
        private const val KEY_GRADIENT_COLORS = "gradient_colors"
        private val ELEMENT_KEYS = listOf(
            Settings.System.QS_TILE_GRADIENT,
            Settings.System.QS_BRIGHTNESS_SLIDER_GRADIENT,
            Settings.System.VOLUME_SLIDER_GRADIENT,
        )
        private const val KEY_CUSTOM_GRADIENT_COLOR_MODE = "custom_gradient_color_mode"
        private const val KEY_CUSTOM_GRADIENT_START_COLOR = "custom_gradient_start_color"
        private const val KEY_CUSTOM_GRADIENT_END_COLOR = "custom_gradient_end_color"

        @JvmStatic
        fun reset(context: Context) {
            val resolver = context.contentResolver
            Settings.System.putIntForUser(
                resolver, Settings.System.QS_TILE_GRADIENT, 0,
                UserHandle.USER_CURRENT
            )
            Settings.System.putIntForUser(
                resolver, Settings.System.QS_BRIGHTNESS_SLIDER_GRADIENT, 0,
                UserHandle.USER_CURRENT
            )
            Settings.System.putIntForUser(
                resolver, Settings.System.VOLUME_SLIDER_GRADIENT, 0,
                UserHandle.USER_CURRENT
            )
            Settings.System.putIntForUser(
                resolver, Settings.System.CUSTOM_GRADIENT_COLOR_MODE, 0,
                UserHandle.USER_CURRENT
            )
            Settings.System.putIntForUser(
                resolver, Settings.System.CUSTOM_GRADIENT_START_COLOR, 0,
                UserHandle.USER_CURRENT
            )
            Settings.System.putIntForUser(
                resolver, Settings.System.CUSTOM_GRADIENT_END_COLOR, 0,
                UserHandle.USER_CURRENT
            )
            Settings.System.putIntForUser(
                resolver, Settings.System.CUSTOM_GRADIENT_ANGLE, 0,
                UserHandle.USER_CURRENT
            )
        }

        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER = BaseSearchIndexProvider(R.xml.gradient_settings)
    }
}
