/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */
package org.synkaeon.settings.fragments.themes

import android.content.Context
import android.os.Bundle
import android.os.UserHandle
import android.provider.Settings
import android.view.View
import androidx.preference.Preference

import com.android.internal.logging.nano.MetricsProto

import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.android.settings.search.BaseSearchIndexProvider
import com.android.settingslib.search.SearchIndexable

/**
 * The fine tuning of Liquid Glass, whose switch and style are on [GlassBlurSettings]. A preview of
 * the shade at the top follows the refraction and the dual tone as they change.
 */
@SearchIndexable
class LiquidGlassSettings : SettingsPreferenceFragment() {

    private var preview: LiquidGlassPreviewView? = null

    override fun onCreate(icicle: Bundle?) {
        super.onCreate(icicle)
        addPreferencesFromResource(R.xml.liquid_glass_settings)

        findPreference<Preference>(LiquidGlassPreviewView.KEY_REFRACTION)
            ?.setOnPreferenceChangeListener { _, newValue ->
                applyToPreview { it.setRefraction((newValue as Number).toInt()) }
                true
            }
        findPreference<Preference>(LiquidGlassPreviewView.KEY_SLIDER_STYLE)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val ios = newValue.toString().toIntOrNull() == LiquidGlassPreviewView.SLIDER_IOS
                applyToPreview { it.setIosSliders(ios) }
                true
            }
        findPreference<Preference>(LiquidGlassPreviewView.KEY_DUAL_TONE)
            ?.setOnPreferenceChangeListener { _, newValue ->
                applyToPreview { it.setDualTone(newValue as Boolean) }
                true
            }
    }

    override fun onResume() {
        super.onResume()
        // Search opens this page with Liquid Glass off too.
        preferenceScreen.isEnabled = Settings.Secure.getIntForUser(
            requireContext().contentResolver, ShadeLook.KEY_LIQUID_GLASS, 0,
            UserHandle.USER_CURRENT) != 0
        val hidden = hiddenKeys(requireContext())
        IOS_KEYS.forEach { findPreference<Preference>(it)?.isVisible = it !in hidden }
        applyToPreview { }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // The pinned header sits above the list, so the preview stays in view while the options
        // below it scroll.
        preview = setPinnedHeaderView(R.layout.liquid_glass_preview_pinned)
            .findViewById(R.id.liquid_glass_preview)
    }

    /**
     * Pushes the stored settings to the preview, then [change], which carries the value that is
     * being set and is not stored yet.
     */
    private fun applyToPreview(change: (LiquidGlassPreviewView) -> Unit) {
        preview?.let {
            it.applySettings()
            change(it)
        }
    }

    override fun getMetricsCategory(): Int = MetricsProto.MetricsEvent.VIEW_UNKNOWN

    companion object {
        private val IOS_KEYS =
            listOf(LiquidGlassPreviewView.KEY_REFRACTION, "liquid_glass_dispersion")

        // The ColorOS style is frosted and does not refract.
        private fun hiddenKeys(context: Context): List<String> =
            if (LiquidGlassPreviewView.readStyle(context) == LiquidGlassPreviewView.STYLE_IOS) {
                emptyList()
            } else {
                IOS_KEYS
            }

        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER =
            object : BaseSearchIndexProvider(R.xml.liquid_glass_settings) {
                override fun getNonIndexableKeys(context: Context): List<String> =
                    super.getNonIndexableKeys(context) + hiddenKeys(context)
            }
    }
}
