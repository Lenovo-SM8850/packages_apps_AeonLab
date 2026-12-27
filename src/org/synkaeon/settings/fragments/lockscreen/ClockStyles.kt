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
import com.android.settings.preferences.BasePreferenceFragment

import org.synkaeon.settings.preferences.showConfirmDialog
import org.synkaeon.settings.utils.PreferenceUtils

class ClockStyles : BasePreferenceFragment(R.xml.clock_styles),
    Preference.OnPreferenceChangeListener {

    private val firstLaunch: Boolean 
        get() = Settings.System.getInt(requireContext().contentResolver, "custom_clock_disclaimer_dismissed", 0) == 0

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        super.onCreatePreferences(savedInstanceState, rootKey)

        if (firstLaunch) showDisclaimer()
    }

    override fun onResume() {
        super.onResume()
        PreferenceUtils.reloadCustomPrimarySwitches(getPreferenceScreen())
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
