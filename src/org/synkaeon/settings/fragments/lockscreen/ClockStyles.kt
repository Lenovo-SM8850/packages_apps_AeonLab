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

package org.synkaeon.settings.fragments.lockscreen

import android.os.Bundle
import android.os.UserHandle
import android.provider.Settings

import androidx.preference.Preference

import com.android.settings.R
import com.android.settings.display.CustomizableLockScreenUtils
import com.android.settings.preferences.BasePreferenceFragment
import com.android.settingslib.widget.SelectorWithWidgetPreference

import org.synkaeon.settings.preferences.showConfirmDialog
import org.synkaeon.settings.utils.PreferenceUtils

class ClockStyles : BasePreferenceFragment(R.xml.clock_styles),
    Preference.OnPreferenceChangeListener {

    companion object {
        private const val KEY_DEFAULT_CLOCK = "lockscreen_clock_default"
        private const val KEY_CUSTOM_CLOCK = "lockscreen_custom_clock_style"
    }

    private var mDefaultClock: SelectorWithWidgetPreference? = null
    private var mCustomClock: SelectorWithWidgetPreference? = null

    private val firstLaunch: Boolean 
        get() = Settings.System.getInt(requireContext().contentResolver, "custom_clock_disclaimer_dismissed", 0) == 0

    // BasePreferenceFragment adds the XML in onCreate, after onCreatePreferences has run.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        mDefaultClock = findPreference(KEY_DEFAULT_CLOCK)
        mCustomClock = findPreference(KEY_CUSTOM_CLOCK)

        mDefaultClock?.setOnClickListener {
            ClockUtils.applyClockStyle(requireContext(), 0)
            updateClockChoice()
        }
        mDefaultClock?.setExtraWidgetOnClickListener { openWallpaperApp() }
        mDefaultClock?.setExtraWidgetContentDescription(
            getString(R.string.style_and_wallpaper_settings_title)
        )
        updateClockChoice()

        if (firstLaunch) showDisclaimer()
    }

    override fun onResume() {
        super.onResume()
        PreferenceUtils.reloadCustomPrimarySwitches(getPreferenceScreen())
        updateClockChoice()
    }

    private fun updateClockChoice() {
        val ctx = context ?: return
        val style = Settings.Secure.getIntForUser(
            ctx.contentResolver,
            Settings.Secure.LOCK_SCREEN_CUSTOM_CLOCK_STYLE,
            0,
            UserHandle.USER_CURRENT
        )
        mDefaultClock?.isChecked = style == 0
        mCustomClock?.isChecked = style != 0
        mCustomClock?.summary = ClockUtils.clockNameForId(ctx, style).takeIf { style != 0 }
            ?: ctx.getString(R.string.lockscreen_custom_clock_style_summary)
    }

    private fun openWallpaperApp() {
        val ctx = context ?: return
        val intent = CustomizableLockScreenUtils.newIntent()
        intent.setPackage(ctx.getString(R.string.config_wallpaper_picker_package))
        if (intent.resolveActivity(ctx.packageManager) == null) {
            intent.setPackage(null)
        }
        startActivity(intent)
    }

    override fun onPreferenceChange(preference: Preference, newValue: Any): Boolean {
        return false
    }

    private fun showDisclaimer() {
        val ctx = context ?: return
        showConfirmDialog(
            context = ctx,
            title = ctx.getString(R.string.clock_styles_disclaimer_title),
            message = ctx.getString(R.string.clock_styles_disclaimer_message),
            confirmText = ctx.getString(android.R.string.ok),
            cancelable = false,
            onConfirm = {
                Settings.System.putIntForUser(
                    ctx.contentResolver,
                    "custom_clock_disclaimer_dismissed",
                    1,
                    UserHandle.USER_CURRENT
                )
            },
        )
    }
}
