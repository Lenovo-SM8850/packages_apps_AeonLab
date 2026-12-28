/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */
package org.synkaeon.settings.fragments.themes

import android.os.Bundle
import android.os.UserHandle
import android.provider.Settings
import android.view.WindowManager
import androidx.preference.Preference
import androidx.preference.SwitchPreferenceCompat

import com.android.internal.logging.nano.MetricsProto

import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment

import org.synkaeon.settings.fragments.quicksettings.QsPanelStyleSettings

class ColorOSExperienceSettings : SettingsPreferenceFragment() {

    private lateinit var master: SwitchPreferenceCompat

    override fun onCreate(icicle: Bundle?) {
        super.onCreate(icicle)
        addPreferencesFromResource(R.xml.coloros_experience_settings)

        master = findPreference(KEY_MASTER)!!
        master.isChecked = PARTS.any { readPart(it) }
        // The master switch writes every part, so each part shows its own state. The shade and the
        // volume panel are picked on other pages, and have no row here.
        master.setOnPreferenceChangeListener { _, newValue ->
            val on = newValue == true
            putInt(KEY_MASTER, if (on) 1 else 0)
            PARTS.forEach { part ->
                putInt(part.key, if (on) 1 else 0)
                findPreference<SwitchPreferenceCompat>(part.key)?.isChecked = on
            }
            if (!on) leaveColorOSVolumeStyle()
            true
        }
        PARTS.forEach { part ->
            val pref = findPreference<SwitchPreferenceCompat>(part.key) ?: return@forEach
            // Read and written here, as a part follows the master switch until it is set.
            pref.isChecked = readPart(part)
            pref.setOnPreferenceChangeListener { _, newValue ->
                putInt(part.key, if (newValue == true) 1 else 0)
                // Read the other parts as they are and this one as it is about to be.
                master.isChecked = PARTS.any { if (it == part) newValue == true else readPart(it) }
                true
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // The shade is switched on the Glass & blur page and the volume panel on its style page.
        PARTS.forEach { part ->
            findPreference<SwitchPreferenceCompat>(part.key)?.isChecked = readPart(part)
        }
        master.isChecked = PARTS.any { readPart(it) }

        // Only the media cards of these panels have the lights.
        val panelStyle = QsPanelStyleSettings.getPanelStyle(requireContext().contentResolver)
        findPreference<Preference>(KEY_MEDIA)?.isVisible =
            panelStyle == QsPanelStyleSettings.PANEL_STYLE_COLOROS ||
                panelStyle == QsPanelStyleSettings.PANEL_STYLE_HARMONY
        findPreference<Preference>(KEY_LOCKSCREEN_GLASS)?.let {
            val canBlur = requireContext().getSystemService(WindowManager::class.java)!!
                .isCrossWindowBlurEnabled
            it.isEnabled = canBlur
            it.setSummary(
                if (canBlur) R.string.coloros_experience_lockscreen_glass_summary
                else R.string.shade_look_no_window_blur)
        }
    }

    // The part if it was set, else the master switch, else off. This is the order SystemUI
    // reads them in, and its volume panel style turns the volume part on as well.
    private fun readPart(part: Part): Boolean {
        if (part.key == KEY_VOLUME && isColorOSVolumeStyle()) return true
        val resolver = requireContext().contentResolver
        val own = Settings.Secure.getIntForUser(resolver, part.key, UNSET, UserHandle.USER_CURRENT)
        if (own != UNSET) return own == 1
        return Settings.Secure.getIntForUser(
            resolver, KEY_MASTER, 0, UserHandle.USER_CURRENT) == 1
    }

    // SystemUI draws the ColorOS volume panel for this style too, whatever cos_volume says.
    private fun isColorOSVolumeStyle(): Boolean =
        Settings.Secure.getIntForUser(requireContext().contentResolver, KEY_VOLUME_PANEL_STYLE,
            VolumePanelPreviewView.STOCK, UserHandle.USER_CURRENT) == VolumePanelPreviewView.COLOR_OS

    private fun leaveColorOSVolumeStyle() {
        if (isColorOSVolumeStyle()) putInt(KEY_VOLUME_PANEL_STYLE, VolumePanelPreviewView.STOCK)
    }

    private fun putInt(key: String, value: Int) =
        Settings.Secure.putIntForUser(
            requireContext().contentResolver, key, value, UserHandle.USER_CURRENT)

    // The parts of the COS experience that exist in SystemUI. Keys match the CosFeature enum
    // there.
    private class Part(val key: String)

    private companion object {
        const val KEY_MASTER = "cos_experience"
        const val KEY_MEDIA = "cos_media"
        const val KEY_VOLUME = "cos_volume"
        const val KEY_LOCKSCREEN_GLASS = "cos_lockscreen_glass"
        const val KEY_VOLUME_PANEL_STYLE = "volume_panel_style"
        const val UNSET = -1

        val PARTS = listOf(
            Part(KEY_MEDIA),
            Part(KEY_VOLUME),
            Part("cos_mobile_icons"),
            Part(KEY_LOCKSCREEN_GLASS),
            Part("cos_shade"),
        )
    }

    override fun getMetricsCategory(): Int = MetricsProto.MetricsEvent.VIEW_UNKNOWN
}
