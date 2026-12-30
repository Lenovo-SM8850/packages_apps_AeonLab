/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */
package org.synkaeon.settings.fragments.themes

import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.content.res.Configuration
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceManager
import androidx.preference.TwoStatePreference

import com.android.internal.logging.nano.MetricsProto

import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.android.settings.search.BaseSearchIndexProvider
import com.android.settingslib.search.SearchIndexable
import com.android.settingslib.widget.LayoutPreference

import java.util.function.Consumer

import kotlin.math.roundToInt

import org.synkaeon.settings.preferences.CustomSeekBarPreference
import org.synkaeon.settings.preferences.GlobalSettingSwitchPreference
import org.synkaeon.settings.preferences.GlobalSettingsStore
import org.synkaeon.settings.preferences.SecureSettingSwitchPreference
import org.synkaeon.settings.preferences.SecureSettingsStore
import org.synkaeon.settings.preferences.SystemSettingSwitchPreference
import org.synkaeon.settings.preferences.SystemSettingsStore
import org.synkaeon.settings.utils.PreferenceUtils
import org.synkaeon.settings.utils.RelatedLinks
import org.synkaeon.settings.widget.StyleThumbs

/**
 * The glass and blur page. Window blur comes first, then Liquid Glass, as both are for the whole
 * system, then the look of the shade. A setting that another keeps off the shade says which.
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
        loadPreferences()
    }

    private fun loadPreferences() {
        addPreferencesFromResource(R.xml.glass_blur_settings)
        RelatedLinks.update(this)

        findPreference<Preference>(KEY_WINDOW_BLURS)?.setOnPreferenceChangeListener { _, newValue ->
            preview?.showScene(LiquidGlassPreviewView.Scene.SHADE)
            Settings.Global.putInt(requireContext().contentResolver,
                Settings.Global.DISABLE_WINDOW_BLURS, if (newValue as Boolean) 0 else 1)
        }
        findPreference<Preference>(KEY_BLUR_STRENGTH)?.setOnPreferenceChangeListener { _, newValue ->
            preview?.showScene(LiquidGlassPreviewView.Scene.SHADE)
            Settings.Secure.putFloat(requireContext().contentResolver,
                KEY_BLUR_STRENGTH, (newValue as Int).toFloat())
        }

        findPreference<ListPreference>(KEY_EDGE_STYLE)?.apply {
            setOnPreferenceChangeListener { _, newValue ->
                preview?.showScene(LiquidGlassPreviewView.Scene.SHADE)
                updateEdgeAngle(newValue.toString())
                true
            }
            updateEdgeAngle(value)
        }

        PreferenceUtils.getAllPreferences(preferenceScreen)
            .filterIsInstance<CustomSeekBarPreference>()
            .forEach { pref ->
                pref.setOnDragListener({ value ->
                    preview?.showScene(LiquidGlassPreviewView.Scene.SHADE)
                    preview?.preview(pref.key, value)
                    thumbs.forEach { it?.preview(pref.key, value) }
                }) {
                    preview?.applySettings()
                    thumbs.forEach { it?.applySettings() }
                }
            }
        SWITCH_SCENES.forEach { (key, scene) ->
            findPreference<Preference>(key)?.setOnPreferenceChangeListener { _, _ ->
                preview?.showScene(scene)
                true
            }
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

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        preview?.requestLayout()
    }

    override fun onDestroyView() {
        preview = null
        thumbs.fill(null)
        super.onDestroyView()
    }

    override fun onResume() {
        super.onResume()
        val context = requireContext()
        (ShadeLook.URIS + listOf(
            Settings.Secure.getUriFor(LiquidGlassPreviewView.KEY_STYLE),
            Settings.Global.getUriFor(Settings.Global.DISABLE_WINDOW_BLURS),
            Settings.Secure.getUriFor(KEY_BLUR_STRENGTH),
        )).forEach {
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

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        super.onCreateOptionsMenu(menu, inflater)
        menu.add(Menu.NONE, MENU_RESET, Menu.NONE, R.string.color_picker_reset)
            .setIcon(R.drawable.ic_settings_backup_restore)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId != MENU_RESET) return super.onOptionsItemSelected(item)
        showDialog(DIALOG_RESET)
        return true
    }

    override fun onCreateDialog(dialogId: Int): Dialog =
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.glass_blur_reset_title)
            .setMessage(R.string.glass_blur_reset_message)
            .setPositiveButton(R.string.action_reset) { _, _ -> resetSettings() }
            .setNegativeButton(android.R.string.cancel, null)
            .create()

    override fun getDialogMetricsCategory(dialogId: Int): Int =
        MetricsProto.MetricsEvent.AEONLAB

    /** Removes what this page and the pages of its own below it store, except [KEPT_KEYS]. */
    private fun resetSettings() {
        val context = requireContext()
        val resolver = context.contentResolver
        val user = UserHandle.USER_CURRENT
        PAGES.flatMap {
            PreferenceUtils.getAllPreferences(
                PreferenceManager(context).inflateFromResource(context, it, null))
        }.filter { it.key !in KEPT_KEYS }.forEach { pref ->
            val store = pref.preferenceDataStore
            when {
                pref is SecureSettingSwitchPreference || store is SecureSettingsStore ->
                    Settings.Secure.putStringForUser(resolver, pref.key, null, user)
                pref is SystemSettingSwitchPreference || store is SystemSettingsStore ->
                    Settings.System.putStringForUser(resolver, pref.key, null, user)
                pref is GlobalSettingSwitchPreference || store is GlobalSettingsStore ->
                    Settings.Global.putString(resolver, pref.key, null)
            }
        }
        // Not stored by their preferences.
        Settings.Global.putString(resolver, Settings.Global.DISABLE_WINDOW_BLURS, null)
        (LiquidGlassTabBarApps.KEYS + KEY_BLUR_STRENGTH).forEach {
            Settings.Secure.putStringForUser(resolver, it, null, user)
        }

        preferenceScreen.removeAll()
        loadPreferences()
        bindThumbs()
        preview?.applySettings()
        refresh()
    }

    private fun refresh() {
        // The blur listener can still be called once after it is removed.
        val context = context ?: return
        val look = ShadeLook.read(context)
        // The stored value, also while Battery Saver stops the blur.
        findPreference<TwoStatePreference>(KEY_WINDOW_BLURS)?.isChecked = Settings.Global.getInt(
            context.contentResolver, Settings.Global.DISABLE_WINDOW_BLURS, 0) == 0
        findPreference<CustomSeekBarPreference>(KEY_BLUR_STRENGTH)?.apply {
            value = readBlurStrength(context)
            summary = blurStrengthSummary(look)
        }
        // These do nothing without window blur. What depends on them follows.
        WINDOW_BLUR_KEYS.forEach {
            findPreference<Preference>(it)?.isEnabled = look.hasWindowBlur
        }
        findPreference<Preference>(KEY_SHADE_LOOK)?.summary = describe(look)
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
        findPreference<Preference>(Settings.System.DIALOG_BLUR_ENABLED)?.setSummary(
            if (look.hasWindowBlur) R.string.dialog_blur_summary
            else R.string.shade_look_no_window_blur)

        val glassStyle = LiquidGlassPreviewView.readStyle(context)
        // The thumbnails stand in for the hidden list, so they are off when it is.
        val canPickStyle =
            findPreference<Preference>(LiquidGlassPreviewView.KEY_STYLE)?.isEnabled == true
        thumbs.forEachIndexed { i, thumb ->
            thumb?.let { StyleThumbs.setSelected(it, i == glassStyle) }
            thumb?.isEnabled = canPickStyle
            thumb?.alpha = if (canPickStyle) 1f else DISABLED_ALPHA
        }
    }

    /** A float, which adb can leave at anything. The slider shows the nearest percent of it. */
    private fun readBlurStrength(context: Context): Int {
        val percent = Settings.Secure.getFloat(
            context.contentResolver, KEY_BLUR_STRENGTH, MAX_BLUR_STRENGTH)
        return (percent.takeIf { it.isFinite() }?.coerceIn(0f, MAX_BLUR_STRENGTH)
            ?: MAX_BLUR_STRENGTH).roundToInt()
    }

    // The ColorOS shade has a blur of its own. Dialogs still follow the strength.
    private fun blurStrengthSummary(look: ShadeLook): CharSequence? = when (look.kind) {
        ShadeLook.Kind.COLOROS,
        ShadeLook.Kind.COLOROS_WITH_LIQUID_GLASS -> getString(R.string.shade_look_not_coloros)
        else -> null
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
        private const val MENU_RESET = Menu.FIRST
        private const val DIALOG_RESET = 1
        private val PAGES = listOf(R.xml.glass_blur_settings, R.xml.liquid_glass_settings)
        private val KEPT_KEYS =
            setOf(ShadeLook.KEY_LIQUID_GLASS, LiquidGlassPreviewView.KEY_STYLE)
        private const val KEY_SHADE_LOOK = "shade_look"
        private const val KEY_THUMBS = "liquid_glass_style_thumbs"
        private const val KEY_FINE_TUNING = "liquid_glass_fine_tuning"
        private const val KEY_EDGE_STYLE = "ax_blur_rim_style"
        private const val KEY_EDGE_ANGLE = "ax_blur_rim_light_angle"
        private const val EDGE_STYLE_DIRECTIONAL = "1"
        private const val KEY_WINDOW_BLURS = "window_blurs"
        private const val KEY_BLUR_STRENGTH = "system_blur_radius_pct"
        private const val MAX_BLUR_STRENGTH = 100f
        private const val DISABLED_ALPHA = 0.38f
        /** The place that a switch is for. The one of the shade brings the shade back. */
        private val SWITCH_SCENES = mapOf(
            ShadeLook.KEY_LIQUID_GLASS to LiquidGlassPreviewView.Scene.SHADE,
            LiquidGlassPreviewView.KEY_STYLE to LiquidGlassPreviewView.Scene.SHADE,
            Settings.Secure.SHADE_COLOR_STYLE to LiquidGlassPreviewView.Scene.SHADE,
            ShadeLook.KEY_SHADE_BLUR to LiquidGlassPreviewView.Scene.SHADE,
            "ax_blur_rim_enabled" to LiquidGlassPreviewView.Scene.SHADE,
            "ax_blur_tint_override_enabled" to LiquidGlassPreviewView.Scene.SHADE,
            "ax_blur_tint_override_mode" to LiquidGlassPreviewView.Scene.SHADE,
            Settings.System.DIALOG_BLUR_ENABLED to LiquidGlassPreviewView.Scene.DIALOG,
            GlassPreviewState.KEY_TAB_BARS to LiquidGlassPreviewView.Scene.TAB_BAR,
        )
        private val WINDOW_BLUR_KEYS = arrayOf(
            KEY_BLUR_STRENGTH,
            ShadeLook.KEY_SHADE_BLUR,
            Settings.System.DIALOG_BLUR_ENABLED,
            "ax_blur_rim_enabled",
            "ax_blur_tint_override_enabled",
        )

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
