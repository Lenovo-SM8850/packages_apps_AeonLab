/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.fragments.statusbar

import android.content.Context
import android.os.Bundle
import android.os.UserHandle
import android.provider.Settings
import androidx.preference.EditTextPreference
import androidx.preference.Preference
import com.android.internal.logging.nano.MetricsProto
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.android.settings.search.BaseSearchIndexProvider
import com.android.settingslib.search.SearchIndexable

@SearchIndexable
class StatusBarLyrics : SettingsPreferenceFragment() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        addPreferencesFromResource(R.xml.status_bar_lyrics)
        setupSources()
    }

    override fun onResume() {
        super.onResume()
        findPreference<Preference>(KEY_ISLAND_LYRICS)?.isVisible =
            DynamicIslandChoice.get(requireContext()) == DynamicIslandChoice.ISLAND
    }

    private fun setupSources() {
        val pref = findPreference<EditTextPreference>(KEY_SOURCES) ?: return
        val resolver = requireContext().contentResolver
        val current = Settings.Secure.getStringForUser(
            resolver, KEY_SOURCES, UserHandle.USER_CURRENT
        ).orEmpty()
        pref.text = current
        updateSourcesSummary(pref, current)
        pref.setOnPreferenceChangeListener { _, newValue ->
            val sources = (newValue as String).split(';', '\n')
                .map { it.trim() }
                .filter { it.startsWith("https://", ignoreCase = true) }
                .distinct()
                .joinToString(";")
            Settings.Secure.putStringForUser(resolver, KEY_SOURCES, sources, UserHandle.USER_CURRENT)
            pref.text = sources
            updateSourcesSummary(pref, sources)
            false
        }
    }

    private fun updateSourcesSummary(pref: Preference, sources: String) {
        pref.summary = sources.replace(";", "\n").ifEmpty {
            getString(R.string.dynamic_bar_lyrics_sources_none)
        }
    }

    override fun getMetricsCategory(): Int = MetricsProto.MetricsEvent.AEONLAB

    companion object {
        private const val KEY_ISLAND_LYRICS = "status_bar_dynamic_island_lyrics"
        private const val KEY_SOURCES = Settings.Secure.AX_DYNAMIC_BAR_LYRICS_SOURCES

        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER =
            object : BaseSearchIndexProvider(R.xml.status_bar_lyrics) {
                override fun getNonIndexableKeys(context: Context): List<String> {
                    val keys = super.getNonIndexableKeys(context).toMutableList()
                    if (DynamicIslandChoice.get(context) != DynamicIslandChoice.ISLAND) {
                        keys.add(KEY_ISLAND_LYRICS)
                    }
                    return keys
                }
            }
    }
}
