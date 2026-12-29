/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */
package org.synkaeon.settings.fragments.themes

import android.content.Context
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.view.WindowManager
import androidx.preference.Preference
import androidx.preference.SwitchPreferenceCompat

import com.android.internal.logging.nano.MetricsProto

import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.android.settings.search.BaseSearchIndexProvider
import com.android.settingslib.search.SearchIndexable

import java.util.function.Consumer

import org.synkaeon.settings.fragments.quicksettings.QsPanelStyleSettings
import org.synkaeon.settings.utils.RelatedLinks

@SearchIndexable
class ColorOSExperienceSettings : SettingsPreferenceFragment() {

    private lateinit var master: SwitchPreferenceCompat

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            refresh()
        }
    }
    private val windowBlurListener = Consumer<Boolean> { refresh() }

    override fun onCreate(icicle: Bundle?) {
        super.onCreate(icicle)
        addPreferencesFromResource(R.xml.coloros_experience_settings)
        RelatedLinks.update(this)

        master = findPreference(KEY_MASTER)!!
        master.isChecked = PARTS.any { readPart(it) }
        // The master switch writes every part, so each part shows its own state. The volume panel
        // is picked on its style page, and has no row here.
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
        val context = requireContext()
        (ShadeLook.URIS + PART_URIS).toSet().forEach {
            context.contentResolver.registerContentObserver(
                it, false, observer, UserHandle.USER_ALL)
        }
        context.getSystemService(WindowManager::class.java)!!
            .addCrossWindowBlurEnabledListener(windowBlurListener)
        refresh()
    }

    override fun onPause() {
        val context = requireContext()
        context.getSystemService(WindowManager::class.java)!!
            .removeCrossWindowBlurEnabledListener(windowBlurListener)
        context.contentResolver.unregisterContentObserver(observer)
        super.onPause()
    }

    private fun refresh() {
        // The blur listener can still be called once after it is removed.
        val context = context ?: return
        // Picking a QS panel style can switch the shade, and the volume panel has a style page.
        PARTS.forEach { part ->
            findPreference<SwitchPreferenceCompat>(part.key)?.isChecked = readPart(part)
        }
        master.isChecked = PARTS.any { readPart(it) }

        val look = ShadeLook.read(context)
        findPreference<Preference>(ShadeLook.KEY_COS_SHADE)?.apply {
            isEnabled = look.canDrawColorOSShade
            setSummary(shadeSummary(look))
        }
        findPreference<Preference>(KEY_MEDIA)?.isVisible = hasMediaLights(context)
        findPreference<Preference>(KEY_LOCKSCREEN_GLASS)?.let {
            val canBlur = context.getSystemService(WindowManager::class.java)!!
                .isCrossWindowBlurEnabled
            it.isEnabled = canBlur
            it.setSummary(
                if (canBlur) R.string.coloros_experience_lockscreen_glass_summary
                else R.string.shade_look_no_window_blur)
        }
    }

    private fun shadeSummary(look: ShadeLook): Int = when {
        look.kind == ShadeLook.Kind.NOTHING_PANEL -> R.string.shade_look_not_nothing
        !look.canDrawColorOSShade -> R.string.shade_look_coloros_needs
        !look.isBlurred -> R.string.shade_look_not_blurred
        else -> R.string.coloros_experience_shade_summary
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

    companion object {
        private const val KEY_MASTER = "cos_experience"
        private const val KEY_MEDIA = "cos_media"
        private const val KEY_VOLUME = "cos_volume"
        private const val KEY_LOCKSCREEN_GLASS = "cos_lockscreen_glass"
        private const val KEY_VOLUME_PANEL_STYLE = "volume_panel_style"
        private const val UNSET = -1

        private val PARTS = listOf(
            Part(KEY_MEDIA),
            Part(KEY_VOLUME),
            Part("cos_mobile_icons"),
            Part(KEY_LOCKSCREEN_GLASS),
            Part(ShadeLook.KEY_COS_SHADE),
        )

        private val PART_URIS = (PARTS.map { it.key } + KEY_VOLUME_PANEL_STYLE)
            .map { Settings.Secure.getUriFor(it) }

        // Only the media cards of these panels have the lights.
        private fun hasMediaLights(context: Context): Boolean =
            when (QsPanelStyleSettings.getPanelStyle(context.contentResolver)) {
                QsPanelStyleSettings.PANEL_STYLE_COLOROS,
                QsPanelStyleSettings.PANEL_STYLE_HARMONY -> true
                else -> false
            }

        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER =
            object : BaseSearchIndexProvider(R.xml.coloros_experience_settings) {
                override fun getNonIndexableKeys(context: Context): MutableList<String> {
                    val keys = super.getNonIndexableKeys(context)
                    if (!hasMediaLights(context)) keys.add(KEY_MEDIA)
                    return keys
                }
            }
    }

    override fun getMetricsCategory(): Int = MetricsProto.MetricsEvent.VIEW_UNKNOWN
}
