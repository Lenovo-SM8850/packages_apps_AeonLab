/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */
package org.synkaeon.settings.fragments.themes

import android.content.ContentResolver
import android.content.Context
import android.content.res.Configuration
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import androidx.preference.Preference
import androidx.preference.SwitchPreferenceCompat

import com.android.internal.logging.nano.MetricsProto

import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.android.settings.search.BaseSearchIndexProvider
import com.android.settingslib.search.SearchIndexable

import java.util.function.Consumer

import org.synkaeon.settings.fragments.quicksettings.QsPanelStyleSettings
import org.synkaeon.settings.utils.RelatedLinks
import org.synkaeon.settings.widget.ExpressiveButtonGroup

@SearchIndexable
class ColorOSExperienceSettings : SettingsPreferenceFragment() {

    private lateinit var master: SwitchPreferenceCompat
    private var preview: LiquidGlassPreviewView? = null
    private var sceneGroup: ExpressiveButtonGroup? = null
    private var scene = LiquidGlassPreviewView.Scene.SHADE

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            refresh()
        }
    }
    private val windowBlurListener = Consumer<Boolean> { refresh() }

    override fun onCreate(icicle: Bundle?) {
        super.onCreate(icicle)
        val savedScene = icicle?.getString(STATE_SCENE)
        scene = SCENES.firstOrNull { it.first.name == savedScene }?.first
            ?: LiquidGlassPreviewView.Scene.SHADE
        addPreferencesFromResource(R.xml.coloros_experience_settings)
        RelatedLinks.update(this)

        master = findPreference(ShadeLook.KEY_COS_MASTER)!!
        master.isChecked = PARTS.any { readPart(it) }
        // The master switch writes every part, so each part shows its own state. The volume panel
        // is picked on its style page, and has no row here.
        master.setOnPreferenceChangeListener { _, newValue ->
            val on = newValue == true
            putInt(ShadeLook.KEY_COS_MASTER, if (on) 1 else 0)
            PARTS.forEach { part ->
                putInt(part.key, if (on) 1 else 0)
                findPreference<SwitchPreferenceCompat>(part.key)?.isChecked = on
            }
            if (!on) leaveColorOSVolumeStyle()
            selectScene(LiquidGlassPreviewView.Scene.SHADE)
            preview?.applySettings()
            true
        }
        PARTS.forEach { part ->
            val pref = findPreference<SwitchPreferenceCompat>(part.key) ?: return@forEach
            // Read and written here, as a part follows the master switch until it is set.
            pref.isChecked = readPart(part)
            pref.setOnPreferenceChangeListener { _, newValue ->
                putInt(part.key, if (newValue == true) 1 else 0)
                // Read the other parts as they are and this one as it is about to be.
                master.isChecked = PARTS.any { if (it == part) newValue == true else readPart(it) }
                selectScene(sceneFor(part.key))
                preview?.applySettings()
                true
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val header = setPinnedHeaderView(R.layout.coloros_experience_preview_pinned)
        preview = header.findViewById<LiquidGlassPreviewView>(R.id.coloros_experience_preview)
            .apply {
                setColorOSExperience(true)
                setSceneBottomInset(
                    resources.getDimensionPixelSize(R.dimen.synk_group_height_compact) +
                        resources.getDimensionPixelSize(R.dimen.preview_stage_gap) * 2
                )
                showScene(scene)
            }
        sceneGroup = header.findViewById<ExpressiveButtonGroup>(
            R.id.coloros_experience_scene_group
        ).apply {
            setCompact(true)
        }
        bindScenes()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_SCENE, scene.name)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        preview?.requestLayout()
    }

    override fun onDestroyView() {
        preview = null
        sceneGroup = null
        super.onDestroyView()
    }

    private fun selectScene(next: LiquidGlassPreviewView.Scene) {
        scene = next
        preview?.showScene(next)
        bindScenes()
    }

    private fun bindScenes() {
        val index = SCENES.indexOfFirst { it.first == scene }.coerceAtLeast(0)
        sceneGroup?.bind(SCENES.map { getString(it.second) }, index) { picked ->
            selectScene(SCENES[picked].first)
        }
    }

    private fun sceneFor(key: String): LiquidGlassPreviewView.Scene = when (key) {
        KEY_MOBILE_ICONS -> LiquidGlassPreviewView.Scene.STATUS_ICONS
        KEY_LOCKSCREEN_GLASS -> LiquidGlassPreviewView.Scene.LOCK
        else -> LiquidGlassPreviewView.Scene.SHADE
    }

    override fun onResume() {
        super.onResume()
        val context = requireContext()
        (ShadeLook.URIS + PART_URIS).toSet().forEach {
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
        // Picking a QS panel style can switch the shade, and the volume panel has a style page.
        PARTS.forEach { part ->
            findPreference<SwitchPreferenceCompat>(part.key)?.isChecked = readPart(part)
        }
        master.isChecked = PARTS.any { readPart(it) }

        val look = ShadeLook.read(context)
        findPreference<Preference>(ShadeLook.KEY_COS_SHADE)?.apply {
            isEnabled = look.canDrawColorOSShade
            setSummary(shadeSummary(look))
        }
        findPreference<Preference>(KEY_MEDIA)?.isVisible = hasMediaLights(context)
        findPreference<Preference>(KEY_LOCKSCREEN_GLASS)?.let {
            val canBlur = context.getSystemService(WindowManager::class.java)!!
                .isCrossWindowBlurEnabled
            it.isEnabled = canBlur
            it.setSummary(
                if (canBlur) R.string.coloros_experience_lockscreen_glass_summary
                else R.string.shade_look_no_window_blur)
        }
    }

    private fun shadeSummary(look: ShadeLook): Int = when {
        look.kind == ShadeLook.Kind.NOTHING_PANEL -> R.string.shade_look_not_nothing
        !look.canDrawColorOSShade -> R.string.shade_look_coloros_needs
        !look.isBlurred -> R.string.shade_look_not_blurred
        else -> R.string.coloros_experience_shade_summary
    }

    // The part if it was set, else the master switch, else off. This is the order SystemUI
    // reads them in, and its volume panel style turns the volume part on as well.
    private fun readPart(part: Part): Boolean {
        if (part.key == KEY_VOLUME && isColorOSVolumeStyle()) return true
        return isPartOn(requireContext().contentResolver, part.key)
    }

    // SystemUI draws the ColorOS volume panel for this style too, whatever cos_volume says.
    private fun isColorOSVolumeStyle(): Boolean =
        Settings.Secure.getIntForUser(requireContext().contentResolver, KEY_VOLUME_PANEL_STYLE,
            VolumePanelPreviewView.STOCK, UserHandle.USER_CURRENT) == VolumePanelPreviewView.COLOR_OS

    private fun leaveColorOSVolumeStyle() {
        if (isColorOSVolumeStyle()) putInt(KEY_VOLUME_PANEL_STYLE, VolumePanelPreviewView.STOCK)
    }

    private fun putInt(key: String, value: Int) =
        Settings.Secure.putIntForUser(
            requireContext().contentResolver, key, value, UserHandle.USER_CURRENT)

    // The parts of the COS experience that exist in SystemUI. Keys match the CosFeature enum
    // there.
    private class Part(val key: String)

    companion object {
        internal const val KEY_MEDIA = "cos_media"
        internal const val KEY_MOBILE_ICONS = "cos_mobile_icons"
        internal const val KEY_LOCKSCREEN_GLASS = "cos_lockscreen_glass"
        private const val KEY_VOLUME = "cos_volume"
        private const val KEY_VOLUME_PANEL_STYLE = "volume_panel_style"
        private const val STATE_SCENE = "coloros_experience_scene"

        private val SCENES = listOf(
            LiquidGlassPreviewView.Scene.SHADE to R.string.liquid_glass_shade_category,
            LiquidGlassPreviewView.Scene.STATUS_ICONS to
                R.string.coloros_experience_preview_status_icons,
            LiquidGlassPreviewView.Scene.LOCK to R.string.lock_screen_title,
        )

        private val PARTS = listOf(
            Part(KEY_MEDIA),
            Part(KEY_VOLUME),
            Part(KEY_MOBILE_ICONS),
            Part(KEY_LOCKSCREEN_GLASS),
            Part(ShadeLook.KEY_COS_SHADE),
        )

        private val PART_URIS = (PARTS.map { it.key } + KEY_VOLUME_PANEL_STYLE)
            .map { Settings.Secure.getUriFor(it) }

        /** Effective value of a ColorOS experience part: its own value, else master, else off. */
        internal fun isPartOn(resolver: ContentResolver, key: String): Boolean {
            val master = Settings.Secure.getIntForUser(
                resolver, ShadeLook.KEY_COS_MASTER, 0, UserHandle.USER_CURRENT)
            return Settings.Secure.getIntForUser(resolver, key, master, UserHandle.USER_CURRENT) == 1
        }

        // Only the media cards of these panels have the lights.
        internal fun hasMediaLights(context: Context): Boolean =
            when (QsPanelStyleSettings.getPanelStyle(context.contentResolver)) {
                QsPanelStyleSettings.PANEL_STYLE_COLOROS,
                QsPanelStyleSettings.PANEL_STYLE_HARMONY -> true
                else -> false
            }

        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER =
            object : BaseSearchIndexProvider(R.xml.coloros_experience_settings) {
                override fun getNonIndexableKeys(context: Context): MutableList<String> {
                    val keys = super.getNonIndexableKeys(context)
                    if (!hasMediaLights(context)) keys.add(KEY_MEDIA)
                    return keys
                }
            }
    }

    override fun getMetricsCategory(): Int = MetricsProto.MetricsEvent.VIEW_UNKNOWN
}
