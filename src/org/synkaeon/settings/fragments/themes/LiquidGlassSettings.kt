/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */
package org.synkaeon.settings.fragments.themes

import android.content.Context
import android.os.Bundle
import android.view.View
import androidx.preference.Preference
import androidx.preference.PreferenceGroup

import com.android.internal.logging.nano.MetricsProto

import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.android.settings.search.BaseSearchIndexProvider
import com.android.settingslib.search.SearchIndexable

import org.synkaeon.settings.utils.PreferenceUtils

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
        updateStates(ShadeLook.read(requireContext()))
        val hidden = hiddenKeys(requireContext())
        (IOS_KEYS + LiquidGlassPreviewView.KEY_SLIDER_STYLE).forEach {
            findPreference<Preference>(it)?.isVisible = it !in hidden
        }
        applyToPreview { }
    }

    // Search opens this page with Liquid Glass off too.
    private fun updateStates(look: ShadeLook) {
        PreferenceUtils.getAllPreferences(preferenceScreen)
            .filter { it !is PreferenceGroup && it.key != KEY_INFO }
            .forEach { it.isEnabled = isUsed(it.key, look) }
        findPreference<Preference>(KEY_INFO)?.apply {
            isVisible = !look.isLiquidGlassOn || !look.isShadeBlurOn
            setTitle(
                if (look.isLiquidGlassOn) R.string.liquid_glass_fine_tuning_needs_blur
                else R.string.liquid_glass_fine_tuning_needs_glass
            )
        }
        findPreference<Preference>(LiquidGlassPreviewView.KEY_DUAL_TONE)?.setSummary(
            when {
                !look.isLiquidGlassOn -> R.string.liquid_glass_dual_tone_summary
                look.kind == ShadeLook.Kind.NOTHING_PANEL -> R.string.shade_look_not_nothing
                look.kind == ShadeLook.Kind.COLOROS -> R.string.shade_look_not_coloros
                !look.isBlurred -> R.string.shade_look_not_blurred
                else -> R.string.liquid_glass_dual_tone_summary
            }
        )
    }

    private fun isUsed(key: String, look: ShadeLook): Boolean = when {
        !look.isLiquidGlassOn -> look.kind == ShadeLook.Kind.COLOROS && key in COLOROS_SHADE_KEYS
        key == LiquidGlassPreviewView.KEY_DUAL_TONE ->
            look.kind == ShadeLook.Kind.LIQUID_GLASS ||
                look.kind == ShadeLook.Kind.COLOROS_WITH_LIQUID_GLASS
        !look.isShadeBlurOn -> key in WINDOW_KEYS
        else -> true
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

        private const val KEY_INFO = "liquid_glass_fine_tuning_info"

        /** What the ColorOS shade takes with Liquid Glass off. */
        private val COLOROS_SHADE_KEYS = setOf("liquid_glass_qs_blur", "liquid_glass_notif_tint")

        /** What the window manager hands to the glass of all windows, with the shade blur off too. */
        private val WINDOW_KEYS =
            IOS_KEYS + listOf("liquid_glass_tint", "liquid_glass_highlight")

        // The ColorOS style is frosted and does not refract. The modular panels have sliders of
        // their own.
        private fun hiddenKeys(context: Context): List<String> = buildList {
            if (LiquidGlassPreviewView.readStyle(context) != LiquidGlassPreviewView.STYLE_IOS) {
                addAll(IOS_KEYS)
            }
            if (ShadeLook.hasModularPanel(context)) add(LiquidGlassPreviewView.KEY_SLIDER_STYLE)
        }

        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER =
            object : BaseSearchIndexProvider(R.xml.liquid_glass_settings) {
                override fun getNonIndexableKeys(context: Context): List<String> =
                    super.getNonIndexableKeys(context) + hiddenKeys(context)
            }
    }
}
