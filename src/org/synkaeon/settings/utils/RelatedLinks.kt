/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.utils

import android.content.Context
import android.provider.Settings
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import com.android.settings.accessibility.VibrationPreferenceController
import com.android.settings.accessibility.VibrationSettings
import com.android.settings.display.AmbientDisplayAlwaysOnPreferenceScreen
import com.android.settings.display.AmbientPreferenceFragment
import com.android.settings.display.LightsSettings
import com.android.settings.display.LightsSettingsPreferenceController
import com.android.settings.gestures.GestureSettings
import com.android.settings.gestures.GesturesSettingPreferenceController
import com.android.settings.notification.StatusBarSettings
import com.android.settings.notification.StatusBarSettingsPreferenceController
import com.android.settings.system.ShadePanelsFragment
import com.android.settings.system.ShadePanelsPreferenceController
import com.android.settings.system.SystemUpdatePreferenceController
import com.android.settings.system.SystemUpdateRepository

/** The related settings card at the end of a page. */
object RelatedLinks {

    private const val KEY_RELATED_SETTINGS = "related_settings"
    private const val PREFIX_WALLPAPER_AND_STYLE = "wallpaper_and_style"

    /**
     * Hides the links to pages that are not there. Call once the preferences are added, as the card
     * only draws what is visible when it is shown.
     */
    @JvmStatic
    fun update(fragment: PreferenceFragmentCompat) {
        val links = fragment.findPreference<PreferenceGroup>(KEY_RELATED_SETTINGS)!!
        val context = fragment.requireContext()
        for (i in 0 until links.preferenceCount) {
            val link = links.getPreference(i)
            link.isVisible = prepare(context, link)
        }
    }

    /** Sets the intent of [link] where it is not fixed, and returns whether its page is there. */
    private fun prepare(context: Context, link: Preference): Boolean {
        // The wallpaper app differs between builds, so its intent is not in the XML.
        if (link.key.startsWith(PREFIX_WALLPAPER_AND_STYLE)) {
            link.intent = WallpaperAppUtils.intent(context)
        }
        val intent = link.intent
        if (intent?.action == Settings.ACTION_SYSTEM_UPDATE_SETTINGS) {
            link.intent = SystemUpdateRepository(context).getSystemUpdateIntent()
                ?: return false
            return SystemUpdatePreferenceController(context, link.key).isAvailable
        }
        if (intent != null) {
            // Intent.resolveActivity() takes a named component on trust.
            return context.packageManager.resolveActivity(intent, 0) != null
        }
        return when (link.fragment) {
            AmbientPreferenceFragment::class.java.name ->
                AmbientDisplayAlwaysOnPreferenceScreen(context).isAvailable(context)
            GestureSettings::class.java.name ->
                GesturesSettingPreferenceController(context, link.key).isAvailable
            LightsSettings::class.java.name ->
                LightsSettingsPreferenceController(context, link.key).isAvailable
            ShadePanelsFragment::class.java.name ->
                ShadePanelsPreferenceController.isDualShadeAvailable(context)
            StatusBarSettings::class.java.name ->
                StatusBarSettingsPreferenceController(context, link.key).isAvailable
            VibrationSettings::class.java.name ->
                VibrationPreferenceController(context, link.key).isAvailable
            else -> true
        }
    }
}
