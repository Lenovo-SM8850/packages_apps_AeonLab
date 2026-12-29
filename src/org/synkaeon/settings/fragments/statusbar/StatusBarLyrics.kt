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
import org.synkaeon.settings.utils.RelatedLinks

@SearchIndexable
class StatusBarLyrics : SettingsPreferenceFragment() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        addPreferencesFromResource(R.xml.status_bar_lyrics)
        RelatedLinks.update(this)
        setupSources()
    }

    override fun onResume() {
        super.onResume()
        findPreference<Preference>(KEY_ISLAND_LYRICS)?.let {
            it.isVisible = DynamicIslandChoice.get(requireContext()) == DynamicIslandChoice.ISLAND
            // The lyrics are a part of the media card.
            val hasMediaCard = Settings.System.getIntForUser(
                requireContext().contentResolver, KEY_ISLAND_MEDIA_CONTROLS, 1,
                UserHandle.USER_CURRENT
            ) != 0
            it.isEnabled = hasMediaCard
            it.setSummary(
                if (hasMediaCard) R.string.dynamic_island_lyrics_summary
                else R.string.dynamic_island_lyrics_unavailable
            )
        }
        findPreference<EditTextPreference>(KEY_SOURCES)?.let { showSources(it, readSources()) }
    }

    private fun readSources(): String =
        Settings.Secure.getStringForUser(
            requireContext().contentResolver, KEY_SOURCES, UserHandle.USER_CURRENT
        ).orEmpty()

    private fun setupSources() {
        val pref = findPreference<EditTextPreference>(KEY_SOURCES) ?: return
        val resolver = requireContext().contentResolver
        pref.setOnPreferenceChangeListener { _, newValue ->
            val sources = (newValue as String).split(';', '\n')
                .map { it.trim() }
                .filter { it.startsWith("https://", ignoreCase = true) }
                .distinct()
                .joinToString(";")
            Settings.Secure.putStringForUser(resolver, KEY_SOURCES, sources, UserHandle.USER_CURRENT)
            showSources(pref, sources)
            false
        }
    }

    private fun showSources(pref: EditTextPreference, sources: String) {
        pref.text = sources
        pref.summary = sources.replace(";", "\n").ifEmpty {
            getString(R.string.dynamic_bar_lyrics_sources_none)
        }
    }

    override fun getMetricsCategory(): Int = MetricsProto.MetricsEvent.AEONLAB

    companion object {
        private const val KEY_ISLAND_LYRICS = "status_bar_dynamic_island_lyrics"
        private const val KEY_ISLAND_MEDIA_CONTROLS = "status_bar_dynamic_island_media_controls"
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
