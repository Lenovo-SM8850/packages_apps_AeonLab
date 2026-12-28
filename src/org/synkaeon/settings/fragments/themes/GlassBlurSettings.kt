/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */
package org.synkaeon.settings.fragments.themes

import android.content.Context
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.SwitchPreferenceCompat

import com.android.internal.logging.nano.MetricsProto

import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.android.settings.search.BaseSearchIndexProvider
import com.android.settingslib.search.SearchIndexable
import com.android.settingslib.widget.LayoutPreference

import java.util.function.Consumer

import org.synkaeon.settings.widget.StyleThumbs

/**
 * The glass and blur page. The settings that decide on the look of the shade come first, under the
 * look they add up to, and each one that another keeps off the shade says which.
 */
@SearchIndexable
class GlassBlurSettings : SettingsPreferenceFragment() {

    private var preview: LiquidGlassPreviewView? = null
    private val thumbs = arrayOfNulls<LiquidGlassPreviewView>(2)

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            refresh()
        }
    }
    private val windowBlurListener = Consumer<Boolean> { refresh() }

    override fun onCreate(icicle: Bundle?) {
        super.onCreate(icicle)
        addPreferencesFromResource(R.xml.glass_blur_settings)

        // It follows the ColorOS experience until it is set, so it is read and written here.
        findPreference<Preference>(ShadeLook.KEY_COS_SHADE)?.setOnPreferenceChangeListener {
                _, newValue ->
            Settings.Secure.putIntForUser(requireContext().contentResolver,
                ShadeLook.KEY_COS_SHADE, if (newValue == true) 1 else 0, UserHandle.USER_CURRENT)
        }

        findPreference<ListPreference>(KEY_EDGE_STYLE)?.apply {
            setOnPreferenceChangeListener { _, newValue ->
                updateEdgeAngle(newValue.toString())
                true
            }
            updateEdgeAngle(value)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // The pinned header sits above the list, so the preview stays in view while the options
        // below it scroll.
        preview = setPinnedHeaderView(R.layout.liquid_glass_preview_pinned)
            .findViewById(R.id.liquid_glass_preview)
        bindThumbs()
    }

    override fun onDestroyView() {
        preview = null
        thumbs.fill(null)
        super.onDestroyView()
    }

    override fun onResume() {
        super.onResume()
        val context = requireContext()
        (ShadeLook.URIS + Settings.Secure.getUriFor(LiquidGlassPreviewView.KEY_STYLE)).forEach {
            context.contentResolver.registerContentObserver(
                it, false, observer, UserHandle.USER_ALL)
        }
        context.getSystemService(WindowManager::class.java)!!
            .addCrossWindowBlurEnabledListener(windowBlurListener)
        refresh()
    }

    override fun onPause() {
        val context = requireContext()
        context.getSystemService(WindowManager::class.java)!!
            .removeCrossWindowBlurEnabledListener(windowBlurListener)
        context.contentResolver.unregisterContentObserver(observer)
        super.onPause()
    }

    private fun refresh() {
        // The blur listener can still be called once after it is removed.
        val context = context ?: return
        val look = ShadeLook.read(context)
        findPreference<Preference>(KEY_SHADE_LOOK)?.summary = describe(look)
        findPreference<SwitchPreferenceCompat>(ShadeLook.KEY_COS_SHADE)?.apply {
            isChecked = look.isColorOSShadeOn
            isEnabled = look.canDrawColorOSShade
            setSummary(colorOSShadeSummary(look))
        }
        findPreference<Preference>(ShadeLook.KEY_LIQUID_GLASS)
            ?.setSummary(liquidGlassSummary(look))
        findPreference<Preference>(Settings.Secure.SHADE_COLOR_STYLE)?.apply {
            isEnabled = look.kind != ShadeLook.Kind.NOTHING_PANEL
            setSummary(shadeStyleSummary(look))
        }
        findPreference<Preference>(ShadeLook.KEY_SHADE_BLUR)
            ?.setSummary(shadeBlurSummary(look))
        // The ColorOS shade takes a part of them without Liquid Glass.
        findPreference<Preference>(KEY_FINE_TUNING)?.isEnabled =
            look.isLiquidGlassOn || look.kind == ShadeLook.Kind.COLOROS
        findPreference<Preference>(Settings.System.DIALOG_BLUR_ENABLED)?.apply {
            isEnabled = look.hasWindowBlur
            setSummary(if (look.hasWindowBlur) R.string.dialog_blur_summary
                else R.string.shade_look_no_window_blur)
        }

        preview?.applySettings()
        val glassStyle = LiquidGlassPreviewView.readStyle(context)
        val refraction = LiquidGlassPreviewView.readRefraction(context)
        thumbs.forEachIndexed { i, thumb ->
            thumb?.setRefraction(refraction)
            thumb?.let { StyleThumbs.setSelected(it, i == glassStyle) }
        }
    }

    private fun describe(look: ShadeLook): CharSequence = when (look.kind) {
        ShadeLook.Kind.NOTHING_PANEL -> getString(R.string.shade_look_nothing)
        ShadeLook.Kind.COLOROS -> getString(R.string.shade_look_coloros)
        ShadeLook.Kind.COLOROS_WITH_LIQUID_GLASS ->
            getString(R.string.shade_look_coloros_liquid_glass)
        ShadeLook.Kind.LIQUID_GLASS -> getString(R.string.liquid_glass_title)
        ShadeLook.Kind.STYLE -> resources.getStringArray(
            if (look.isBlurred) R.array.shade_color_style_entries
            else R.array.shade_look_solid_entries
        )[look.style]
    }

    private fun colorOSShadeSummary(look: ShadeLook): Int = when {
        look.kind == ShadeLook.Kind.NOTHING_PANEL -> R.string.shade_look_not_nothing
        !look.canDrawColorOSShade -> R.string.shade_look_coloros_needs
        !look.isBlurred -> R.string.shade_look_not_blurred
        else -> R.string.coloros_experience_shade_summary
    }

    // It is never locked: with the shade blur off or another look on the shade, it still turns the
    // blur of other windows into glass.
    private fun liquidGlassSummary(look: ShadeLook): Int = when {
        look.kind == ShadeLook.Kind.NOTHING_PANEL -> R.string.shade_look_not_nothing
        !look.isBlurred -> R.string.shade_look_not_blurred
        look.kind == ShadeLook.Kind.COLOROS -> R.string.shade_look_not_coloros
        else -> R.string.liquid_glass_use_summary
    }

    // Only the flat Nothing panel locks it: it is what is left when Battery Saver stops the blur.
    private fun shadeStyleSummary(look: ShadeLook): Int = when (look.kind) {
        ShadeLook.Kind.NOTHING_PANEL -> R.string.shade_look_not_nothing
        ShadeLook.Kind.COLOROS,
        ShadeLook.Kind.COLOROS_WITH_LIQUID_GLASS -> R.string.shade_look_not_coloros
        ShadeLook.Kind.LIQUID_GLASS -> R.string.shade_look_not_liquid_glass
        ShadeLook.Kind.STYLE -> R.string.shade_color_style_summary
    }

    private fun shadeBlurSummary(look: ShadeLook): Int = when {
        look.kind == ShadeLook.Kind.NOTHING_PANEL -> R.string.shade_look_not_nothing
        !look.hasWindowBlur -> R.string.shade_look_no_window_blur
        else -> R.string.qs_shade_blur_summary
    }

    /** Only the directional edge has a light. */
    private fun updateEdgeAngle(edgeStyle: String?) {
        findPreference<Preference>(KEY_EDGE_ANGLE)?.isVisible = edgeStyle == EDGE_STYLE_DIRECTIONAL
    }

    private fun bindThumbs() {
        val pref = findPreference<LayoutPreference>(KEY_THUMBS) ?: return
        val ids = intArrayOf(R.id.liquid_glass_thumb_ios, R.id.liquid_glass_thumb_coloros)
        val titles = intArrayOf(R.id.liquid_glass_thumb_ios_title,
            R.id.liquid_glass_thumb_coloros_title)
        for (i in thumbs.indices) {
            val thumb = pref.findViewById<LiquidGlassPreviewView>(ids[i])
            thumb.setMini(true)
            thumb.setGlassStyle(i)
            thumb.contentDescription = pref.findViewById<TextView>(titles[i]).text
            thumb.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            thumb.setOnClickListener { selectStyle(i) }
            thumbs[i] = thumb
        }
    }

    /** Picks a style from a thumbnail, as the list preference does. */
    private fun selectStyle(style: Int) {
        val pref = findPreference<ListPreference>(LiquidGlassPreviewView.KEY_STYLE) ?: return
        val value = style.toString()
        if (pref.isEnabled && value != pref.value && pref.callChangeListener(value)) pref.value = value
    }

    override fun getMetricsCategory(): Int = MetricsProto.MetricsEvent.VIEW_UNKNOWN

    companion object {
        private const val KEY_SHADE_LOOK = "shade_look"
        private const val KEY_THUMBS = "liquid_glass_style_thumbs"
        private const val KEY_FINE_TUNING = "liquid_glass_fine_tuning"
        private const val KEY_EDGE_STYLE = "ax_blur_rim_style"
        private const val KEY_EDGE_ANGLE = "ax_blur_rim_light_angle"
        private const val EDGE_STYLE_DIRECTIONAL = "1"

        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER =
            object : BaseSearchIndexProvider(R.xml.glass_blur_settings) {
                override fun getNonIndexableKeys(context: Context): MutableList<String> {
                    val keys = super.getNonIndexableKeys(context)
                    val style = Settings.Global.getString(context.contentResolver, KEY_EDGE_STYLE)
                    if (style != EDGE_STYLE_DIRECTIONAL) keys.add(KEY_EDGE_ANGLE)
                    return keys
                }
            }
    }
}
