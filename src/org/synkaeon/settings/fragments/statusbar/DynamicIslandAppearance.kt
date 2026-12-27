/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.fragments.statusbar

import android.content.Context
import android.os.Bundle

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

    override fun getMetricsCategory(): Int = MetricsProto.MetricsEvent.AEONLAB

    companion object {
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
