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

import org.synkaeon.settings.preferences.CustomSeekBarPreference
import org.synkaeon.settings.utils.PreferenceUtils

/**
 * The fine tuning of Liquid Glass, whose switch and style are on [GlassBlurSettings]. A preview of
 * the place that a setting is for is at the top and follows it as it changes.
 */
@SearchIndexable
class LiquidGlassSettings : SettingsPreferenceFragment() {

    private var preview: LiquidGlassPreviewView? = null

    override fun onCreate(icicle: Bundle?) {
        super.onCreate(icicle)
        addPreferencesFromResource(R.xml.liquid_glass_settings)

        PreferenceUtils.getAllPreferences(preferenceScreen).forEach { pref ->
            val scene = SCENES[pref.key] ?: LiquidGlassPreviewView.Scene.SHADE
            pref.setOnPreferenceChangeListener { _, _ ->
                preview?.showScene(scene)
                true
            }
            (pref as? CustomSeekBarPreference)?.setOnDragListener({ value ->
                preview?.showScene(scene)
                preview?.preview(pref.key, value)
            }) { preview?.applySettings() }
        }
    }

    override fun onResume() {
        super.onResume()
        updateStates(ShadeLook.read(requireContext()))
        val hidden = hiddenKeys(requireContext())
        (IOS_KEYS + LiquidGlassPreviewView.KEY_SLIDER_STYLE).forEach {
            findPreference<Preference>(it)?.isVisible = it !in hidden
        }
        findPreference<PreferenceGroup>(KEY_CATEGORY)?.let { category ->
            category.isVisible =
                (0 until category.preferenceCount).any { category.getPreference(it).isVisible }
        }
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

    override fun onDestroyView() {
        preview = null
        super.onDestroyView()
    }

    override fun getMetricsCategory(): Int = MetricsProto.MetricsEvent.VIEW_UNKNOWN

    companion object {
        private val IOS_KEYS =
            listOf(LiquidGlassPreviewView.KEY_REFRACTION, "liquid_glass_dispersion")

        /** The settings that are not for the shade. */
        private val SCENES = mapOf(
            GlassPreviewState.KEY_NOTIF_BLUR to LiquidGlassPreviewView.Scene.HEADS_UP,
            GlassPreviewState.KEY_LOCK_BLUR to LiquidGlassPreviewView.Scene.LOCK,
        )

        private const val KEY_INFO = "liquid_glass_fine_tuning_info"
        private const val KEY_CATEGORY = "liquid_glass_category"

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
