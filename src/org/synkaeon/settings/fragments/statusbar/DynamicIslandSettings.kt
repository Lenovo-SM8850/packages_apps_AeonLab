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
import android.os.UserHandle
import android.provider.Settings

import androidx.preference.Preference

import com.android.internal.logging.nano.MetricsProto

import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.android.settings.search.BaseSearchIndexProvider
import com.android.settingslib.search.SearchIndexable
import com.android.settingslib.widget.SelectorWithWidgetPreference
import org.synkaeon.settings.utils.RelatedLinks

@SearchIndexable
class DynamicIslandSettings : SettingsPreferenceFragment() {

    override fun onCreate(icicle: Bundle?) {
        super.onCreate(icicle)
        addPreferencesFromResource(R.xml.dynamic_island_settings)
        RelatedLinks.update(this)

        for ((key, choice) in CHOICES) {
            findPreference<SelectorWithWidgetPreference>(key)?.setOnClickListener {
                DynamicIslandChoice.set(requireContext(), choice)
                updateChoice()
            }
        }

        findPreference<Preference>(KEY_STOPWATCH)?.setOnPreferenceChangeListener { _, newValue ->
            updateTimer(newValue as Boolean)
            true
        }
    }

    override fun onResume() {
        super.onResume()
        updateChoice()
        updateTimer(isStopwatchOn(requireContext()))
    }

    private fun updateChoice() {
        val picked = DynamicIslandChoice.get(requireContext())
        for ((key, choice) in CHOICES) {
            findPreference<SelectorWithWidgetPreference>(key)?.isChecked = choice == picked
        }
        for (key in ISLAND_CATEGORIES) {
            findPreference<Preference>(key)?.isVisible = picked == DynamicIslandChoice.ISLAND
        }
        findPreference<Preference>(KEY_BAR_CATEGORY)?.isVisible = picked == DynamicIslandChoice.BAR
        findPreference<Preference>(KEY_FOOTER_CATEGORY)?.isVisible =
            picked != DynamicIslandChoice.BAR
    }

    // The stopwatch card shows the timers too, so SystemUI ignores the timer switch while it is on.
    private fun updateTimer(stopwatchOn: Boolean) {
        findPreference<Preference>(KEY_TIMER)?.isVisible = !stopwatchOn
    }

    override fun getMetricsCategory(): Int = MetricsProto.MetricsEvent.VIEW_UNKNOWN

    companion object {
        private const val KEY_PAGE = "dynamic_island_settings"
        private const val KEY_CHOICE_BAR = "dynamic_island_choice_bar"
        private const val KEY_BAR_CATEGORY = "dynamic_bar_settings_category"
        private const val KEY_BAR_SETTINGS = "dynamic_bar_settings"
        private const val KEY_FOOTER_CATEGORY = "dynamic_island_footer_category"
        private const val KEY_STOPWATCH = "status_bar_dynamic_island_stopwatch"
        private const val KEY_TIMER = "status_bar_dynamic_island_timer"

        private val CHOICES = mapOf(
            "dynamic_island_choice_off" to DynamicIslandChoice.OFF,
            "dynamic_island_choice_island" to DynamicIslandChoice.ISLAND,
            KEY_CHOICE_BAR to DynamicIslandChoice.BAR,
        )

        private val ISLAND_CATEGORIES = listOf(
            "dynamic_island_appearance_category",
            "dynamic_island_media_category",
            "dynamic_island_clock_category",
            "dynamic_island_connectivity_category",
            "dynamic_island_notifications_category",
            "dynamic_island_system_category",
            "related_settings",
        )

        private fun isStopwatchOn(context: Context): Boolean =
            Settings.System.getIntForUser(
                context.contentResolver, KEY_STOPWATCH, 1, UserHandle.USER_CURRENT
            ) != 0

        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER =
            object : BaseSearchIndexProvider(R.xml.dynamic_island_settings) {
                override fun getNonIndexableKeys(context: Context): List<String> {
                    val keys = super.getNonIndexableKeys(context).toMutableList()
                    val picked = DynamicIslandChoice.get(context)
                    if (picked != DynamicIslandChoice.ISLAND) {
                        val shown = setOf(KEY_PAGE, KEY_CHOICE_BAR, KEY_BAR_SETTINGS)
                        keys += getNonIndexableKeysFromXml(
                            context, R.xml.dynamic_island_settings, true /* suppressAllPage */
                        ).filterNot { it in shown }
                    }
                    if (picked != DynamicIslandChoice.BAR) keys.add(KEY_BAR_SETTINGS)
                    if (isStopwatchOn(context)) keys.add(KEY_TIMER)
                    return keys
                }
            }
    }
}
