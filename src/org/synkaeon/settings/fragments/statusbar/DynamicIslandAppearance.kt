/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.fragments.statusbar

import android.content.Context
import android.os.Bundle
import android.view.View

import com.android.internal.logging.nano.MetricsProto

import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.android.settings.search.BaseSearchIndexProvider
import com.android.settingslib.search.SearchIndexable

import org.synkaeon.settings.preferences.CustomSeekBarPreference
import org.synkaeon.settings.utils.DeviceUtils
import org.synkaeon.settings.utils.PreferenceUtils
import org.synkaeon.settings.widget.ExpressiveButtonGroup

@SearchIndexable
class DynamicIslandAppearance : SettingsPreferenceFragment() {

    private var preview: DynamicIslandPreviewView? = null
    private var modeGroup: ExpressiveButtonGroup? = null
    private var expanded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        addPreferencesFromResource(R.xml.dynamic_island_appearance)
        if (!DeviceUtils.hasDisplayCutout(requireContext())) {
            CUTOUT_KEYS.forEach { removePreference(it) }
        }
        expanded = savedInstanceState?.getBoolean(STATE_EXPANDED) == true

        PreferenceUtils.getAllPreferences(preferenceScreen).forEach { pref ->
            val showsCard = when (pref.key) {
                in COMPACT_KEYS -> false
                in EXPANDED_KEYS -> true
                else -> return@forEach
            }
            pref.setOnPreferenceChangeListener { _, _ ->
                setExpanded(showsCard)
                true
            }
            (pref as? CustomSeekBarPreference)?.setOnDragListener({ value ->
                setExpanded(showsCard)
                preview?.preview(pref.key, value)
            }) {
                preview?.applySettings()
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val header = setPinnedHeaderView(R.layout.dynamic_island_preview_pinned)
        preview = header.findViewById(R.id.dynamic_island_preview)
        modeGroup = header.findViewById(R.id.dynamic_island_preview_mode)
        showMode()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_EXPANDED, expanded)
    }

    override fun onDestroyView() {
        preview = null
        modeGroup = null
        super.onDestroyView()
    }

    private fun setExpanded(value: Boolean) {
        if (expanded == value) return
        expanded = value
        showMode()
    }

    private fun showMode() {
        preview?.setExpanded(expanded)
        modeGroup?.bind(
            listOf(
                getString(R.string.dynamic_island_preview_compact),
                getString(R.string.dynamic_island_preview_expanded),
            ),
            if (expanded) 1 else 0,
        ) { setExpanded(it == 1) }
    }

    override fun getMetricsCategory(): Int = MetricsProto.MetricsEvent.AEONLAB

    companion object {
        private const val STATE_EXPANDED = "expanded"

        private val CUTOUT_KEYS = listOf(
            "status_bar_dynamic_island_landscape_top",
            "status_bar_dynamic_island_cover_cutout",
        )

        private val COMPACT_KEYS = setOf(
            DynamicIslandPreviewView.KEY_WIDTH_SCALE,
            DynamicIslandPreviewView.KEY_HEIGHT_SCALE,
            DynamicIslandPreviewView.KEY_OFFSET_X_DP10,
            DynamicIslandPreviewView.KEY_OFFSET_Y_DP10,
            DynamicIslandPreviewView.KEY_STATUS_GLOW,
        )

        private val EXPANDED_KEYS = setOf(
            DynamicIslandPreviewView.KEY_POPUP_COLOR_MODE,
            DynamicIslandPreviewView.KEY_COVER_CUTOUT,
            DynamicIslandPreviewView.KEY_CARD_TOP_OFFSET,
            DynamicIslandPreviewView.KEY_CARD_SIDE_MARGIN,
            DynamicIslandPreviewView.KEY_CARD_PADDING,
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
