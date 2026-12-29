/*
 * SPDX-FileCopyrightText: Synkaeon
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.fragments.statusbar

import android.os.Bundle
import android.view.View

import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment

import org.synkaeon.settings.preferences.CustomSeekBarPreference
import org.synkaeon.settings.utils.PreferenceUtils
import org.synkaeon.settings.widget.ExpressiveButtonGroup

/**
 * Pins the preview of the status bar above the list of [fragment], with a button for each of
 * [scenes]. The sliders of the page show the values they are dragged over in it.
 */
class StatusBarPreview @JvmOverloads constructor(
    private val fragment: SettingsPreferenceFragment,
    private val scenes: List<StatusBarPreviewView.Scene> = emptyList(),
    private var selected: Int = 0,
) {
    private var view: StatusBarPreviewView? = null

    fun onViewCreated(savedInstanceState: Bundle?) {
        selected = savedInstanceState?.getInt(STATE_SCENE, selected) ?: selected
        val header = fragment.setPinnedHeaderView(R.layout.status_bar_preview_pinned)
        val preview = header.requireViewById<StatusBarPreviewView>(R.id.status_bar_preview)
        view = preview

        val gap = 2 * header.resources.getDimensionPixelSize(R.dimen.preview_stage_gap)
        if (scenes.isEmpty()) {
            preview.setPadding(0, 0, 0, gap)
        } else {
            preview.setPadding(0, 0, 0,
                gap + header.resources.getDimensionPixelSize(R.dimen.synk_group_height_compact))
            val group =
                header.requireViewById<ExpressiveButtonGroup>(R.id.status_bar_preview_scenes)
            group.visibility = View.VISIBLE
            group.setCompact(true)
            bind(group)
        }

        PreferenceUtils.getAllPreferences(fragment.preferenceScreen)
            .filterIsInstance<CustomSeekBarPreference>()
            .forEach { pref ->
                pref.setOnDragListener({ value -> view?.preview(pref.key, value) }) {
                    view?.applySettings()
                }
            }
    }

    fun onSaveInstanceState(outState: Bundle) = outState.putInt(STATE_SCENE, selected)

    fun onDestroyView() {
        view = null
    }

    private fun bind(group: ExpressiveButtonGroup) {
        view?.show(scenes[selected])
        group.bind(scenes.map { group.context.getString(it.label) }, selected) { picked ->
            selected = picked
            bind(group)
        }
    }

    private companion object {
        const val STATE_SCENE = "status_bar_preview_scene"
    }
}
