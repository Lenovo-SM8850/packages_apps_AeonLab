/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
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

import org.synkaeon.settings.utils.DeviceUtils

@SearchIndexable
class DynamicIslandAppearance : SettingsPreferenceFragment() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        addPreferencesFromResource(R.xml.dynamic_island_appearance)
        if (!DeviceUtils.hasDisplayCutout(requireContext())) {
            CUTOUT_KEYS.forEach { removePreference(it) }
        }
    }

    override fun onResume() {
        super.onResume()
        val mediaControls = Settings.System.getIntForUser(
            requireContext().contentResolver, KEY_MEDIA_CONTROLS, 1, UserHandle.USER_CURRENT
        ) != 0
        findPreference<Preference>(KEY_REDESIGNED_MEDIA)?.apply {
            isEnabled = mediaControls
            setSummary(
                if (mediaControls) R.string.dynamic_island_redesigned_media_summary
                else R.string.dynamic_island_redesigned_media_required_summary
            )
        }
    }

    override fun getMetricsCategory(): Int = MetricsProto.MetricsEvent.AEONLAB

    companion object {
        private const val KEY_MEDIA_CONTROLS = "status_bar_dynamic_island_media_controls"
        private const val KEY_REDESIGNED_MEDIA = "status_bar_dynamic_island_redesigned_media"

        private val CUTOUT_KEYS = listOf(
            "status_bar_dynamic_island_landscape_top",
            "status_bar_dynamic_island_cover_cutout",
        )

        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER = object : BaseSearchIndexProvider(R.xml.dynamic_island_appearance) {
            override fun isPageSearchEnabled(context: Context): Boolean =
                DynamicIslandChoice.get(context) == DynamicIslandChoice.ISLAND

            override fun getNonIndexableKeys(context: Context): List<String> {
                val keys = super.getNonIndexableKeys(context).toMutableList()
                if (!DeviceUtils.hasDisplayCutout(context)) keys += CUTOUT_KEYS
                return keys
            }
        }
    }
}
