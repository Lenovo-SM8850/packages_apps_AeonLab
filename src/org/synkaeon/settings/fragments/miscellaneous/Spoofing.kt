/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.fragments.miscellaneous

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemProperties
import android.provider.Settings
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import com.android.internal.logging.nano.MetricsProto.MetricsEvent
import com.android.internal.util.synkaeon.PixelPropsUtils
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.android.settings.core.SubSettingLauncher
import com.android.settings.search.BaseSearchIndexProvider
import com.android.settingslib.search.SearchIndexable
import com.android.settingslib.spa.framework.theme.SettingsSpace

/**
 * Spoofing hub. Compose host for the same entries the old preference screen had: the two
 * Play Integrity switches (TrickyStore, PIF) with their own sub-pages, device identity pages,
 * Tensor targets (non-Tensor devices only), the Photos / Netflix / Snapchat overrides (installed
 * apps only) and a reset action. `res/xml/spoofing.xml` is kept only as the search index source.
 */
@SearchIndexable
class Spoofing : SettingsPreferenceFragment() {

    private val handler = Handler(Looper.getMainLooper())
    private var pendingKill: Runnable? = null
    private var resumeTick by mutableIntStateOf(0)

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requireActivity().title = getString(R.string.spoofing_title)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = ComposeView(requireContext()).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            ExpressiveTheme {
                SpoofingContent(
                    refreshKey = resumeTick,
                    onOpen = ::openPage,
                    onAppSpoofChanged = ::scheduleKill,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Re-read the master switches: they can be flipped from the sub-pages.
        resumeTick++
    }

    override fun onDestroy() {
        super.onDestroy()
        pendingKill?.let { handler.removeCallbacks(it) }
    }

    override fun getMetricsCategory(): Int = MetricsEvent.AEONLAB

    private fun openPage(destination: Class<*>, titleRes: Int) {
        SubSettingLauncher(requireContext())
            .setDestination(destination.name)
            .setTitleRes(titleRes)
            .setSourceMetricsCategory(getMetricsCategory())
            .launch()
    }

    private fun scheduleKill(pkg: String) {
        pendingKill?.let { handler.removeCallbacks(it) }
        Toast.makeText(requireContext(), R.string.spoofing_applying_changes, Toast.LENGTH_SHORT)
            .show()
        val activityManager = requireContext().getSystemService(ActivityManager::class.java)
        pendingKill = Runnable { stopPackage(activityManager, pkg) }.also {
            handler.postDelayed(it, KILL_DELAY_MS)
        }
    }

    companion object {
        private const val TAG = "Spoofing"
        private const val KILL_DELAY_MS = 500L

        private const val TRICKYSTORE_ENABLED_KEY = "spoof_trickystore_enabled"
        private const val TRICKYSTORE_AUTO_KEY = "spoof_trickystore_auto"
        private const val PIF_ENABLED_KEY = "spoof_pif_enabled"
        private const val TRICKYSTORE_DEFAULT_PROP = "ro.synkaeon.spoof.trickystore"
        private const val PIF_DEFAULT_PROP = "ro.synkaeon.spoof.pif"
        private const val PI_PHOTOS_SPOOF = "pi_photos_spoof"
        private const val PI_NETFLIX_SPOOF = "pi_netflix_spoof"
        private const val PI_SNAPCHAT_SPOOF = "pi_snapchat_spoof"
        private const val KEY_TENSOR_TARGETS = "tensor_targets_settings"

        private const val PHOTOS_PACKAGE = "com.google.android.apps.photos"
        private const val NETFLIX_PACKAGE = "com.netflix.mediaclient"
        private const val SNAPCHAT_PACKAGE = "com.snapchat.android"

        // Profile id of the device the framework applies to Netflix
        private const val NETFLIX_PROFILE_ID = "OP15"

        private fun isInstalled(context: Context, pkg: String): Boolean = try {
            context.packageManager.getPackageInfo(pkg, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }

        /** Whether the app has a profile of its own, which the framework takes over its built-in one. */
        private fun hasPerAppSpoof(context: Context, pkg: String): Boolean {
            val resolver = context.contentResolver
            if (Settings.Secure.getInt(
                    resolver, Settings.Secure.PER_APPS_DEVICE_SPOOF_ENABLED, 1) == 0) return false
            return Settings.Secure.getString(resolver, Settings.Secure.PER_APPS_DEVICE_SPOOF)
                .orEmpty().split(",").any { it.startsWith("$pkg:") }
        }

        private fun profileLabel(context: Context, id: String): String =
            context.resources.getStringArray(R.array.perapp_spoof_profiles)
                .firstOrNull { it.substringBefore("|") == id }
                ?.substringAfter("|")
                ?: id

        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER = object : BaseSearchIndexProvider(R.xml.spoofing) {
            override fun getNonIndexableKeys(context: Context): List<String> {
                val keys = super.getNonIndexableKeys(context).toMutableList()
                if (PixelPropsUtils.isTensorPixelDevice()) keys.add(KEY_TENSOR_TARGETS)
                if (!isInstalled(context, PHOTOS_PACKAGE)) keys.add(PI_PHOTOS_SPOOF)
                if (!isInstalled(context, NETFLIX_PACKAGE)) keys.add(PI_NETFLIX_SPOOF)
                if (!isInstalled(context, SNAPCHAT_PACKAGE)) keys.add(PI_SNAPCHAT_SPOOF)
                return keys
            }
        }

        @Composable
        private fun SpoofingContent(
            refreshKey: Int,
            onOpen: (Class<*>, Int) -> Unit,
            onAppSpoofChanged: (String) -> Unit,
        ) {
            val context = LocalContext.current
            val resolver = context.contentResolver

            val isTensor = remember { PixelPropsUtils.isTensorPixelDevice() }
            val photosInstalled = remember(refreshKey) { isInstalled(context, PHOTOS_PACKAGE) }
            val netflixInstalled = remember(refreshKey) { isInstalled(context, NETFLIX_PACKAGE) }
            val snapInstalled = remember(refreshKey) { isInstalled(context, SNAPCHAT_PACKAGE) }
            val netflixPerApp = remember(refreshKey) { hasPerAppSpoof(context, NETFLIX_PACKAGE) }

            val defaultTs = if (SystemProperties.getBoolean(TRICKYSTORE_DEFAULT_PROP, true)) 1 else 0
            val defaultPif = if (SystemProperties.getBoolean(PIF_DEFAULT_PROP, true)) 1 else 0
            var tsEnabled by remember(refreshKey) {
                mutableStateOf(
                    Settings.System.getInt(resolver, TRICKYSTORE_ENABLED_KEY, defaultTs) != 0)
            }
            var pifEnabled by remember(refreshKey) {
                mutableStateOf(Settings.System.getInt(resolver, PIF_ENABLED_KEY, defaultPif) != 0)
            }
            var tsAuto by remember(refreshKey) {
                mutableStateOf(Settings.System.getInt(resolver, TRICKYSTORE_AUTO_KEY, 1) != 0)
            }
            // The framework flips the TrickyStore switch when the automatic one is on.
            DisposableEffect(refreshKey) {
                val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) {
                        tsEnabled = Settings.System.getInt(
                            resolver, TRICKYSTORE_ENABLED_KEY, defaultTs) != 0
                    }
                }
                resolver.registerContentObserver(
                    Settings.System.getUriFor(TRICKYSTORE_ENABLED_KEY), false, observer)
                onDispose { resolver.unregisterContentObserver(observer) }
            }
            var photosSpoof by remember(refreshKey) {
                mutableStateOf(Settings.Secure.getInt(resolver, PI_PHOTOS_SPOOF, 1) != 0)
            }
            var netflixSpoof by remember(refreshKey) {
                mutableStateOf(Settings.Secure.getInt(resolver, PI_NETFLIX_SPOOF, 1) != 0)
            }
            var snapSpoof by remember(refreshKey) {
                mutableStateOf(Settings.Secure.getInt(resolver, PI_SNAPCHAT_SPOOF, 0) != 0)
            }
            var showResetDialog by remember { mutableStateOf(false) }

            if (showResetDialog) {
                ExpressiveConfirmDialog(
                    title = stringResource(R.string.spoofing_reset_defaults_dialog_title),
                    message = stringResource(R.string.spoofing_reset_defaults_dialog_message),
                    confirmText = stringResource(R.string.spoofing_reset_defaults_confirm),
                    destructive = true,
                    onConfirm = {
                        try {
                            TrickyStore.resetAllSpoofDefaults(context)
                            Toast.makeText(
                                context, R.string.spoofing_reset_defaults_done, Toast.LENGTH_SHORT,
                            ).show()
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to reset spoof defaults", e)
                        }
                    },
                    onDismiss = { showResetDialog = false },
                )
            }

            ExpressiveScreen {
                ExpressiveGroup(title = stringResource(R.string.spoofing_integrity_category)) {
                    item {
                        ExpressiveSwitchNavRow(
                            title = stringResource(R.string.tricky_store_title),
                            summary = stringResource(R.string.tricky_store_summary),
                            checked = tsEnabled,
                            onCheckedChange = {
                                tsEnabled = it
                                Settings.System.putInt(
                                    resolver, TRICKYSTORE_ENABLED_KEY, if (it) 1 else 0)
                            },
                            onClick = { onOpen(TrickyStore::class.java, R.string.tricky_store_title) },
                        )
                    }
                    item {
                        ExpressiveSwitchNavRow(
                            title = stringResource(R.string.play_integrity_fix_title),
                            summary = stringResource(R.string.play_integrity_fix_summary),
                            checked = pifEnabled,
                            onCheckedChange = {
                                pifEnabled = it
                                Settings.System.putInt(resolver, PIF_ENABLED_KEY, if (it) 1 else 0)
                            },
                            onClick = {
                                onOpen(PlayIntegrityFix::class.java, R.string.play_integrity_fix_title)
                            },
                        )
                    }
                    item {
                        ExpressiveSwitchRow(
                            titleText = stringResource(R.string.tricky_store_auto_title),
                            summaryText = stringResource(
                                if (pifEnabled) R.string.tricky_store_auto_summary
                                else R.string.tricky_store_auto_unavailable
                            ),
                            isChecked = tsAuto,
                            isEnabled = pifEnabled,
                            onChange = {
                                tsAuto = it
                                Settings.System.putInt(
                                    resolver, TRICKYSTORE_AUTO_KEY, if (it) 1 else 0)
                            },
                        )
                    }
                }

                ExpressiveGroup(title = stringResource(R.string.spoofing_identity_category)) {
                    item {
                        ExpressiveNavRow(
                            title = stringResource(R.string.user_selectable_app_spoofing_title),
                            summary = stringResource(R.string.user_selectable_app_spoofing_summary),
                            onClick = {
                                onOpen(
                                    UserSelectedAppSpoofSettings::class.java,
                                    R.string.user_selectable_app_spoofing_title,
                                )
                            },
                        )
                    }
                    item {
                        ExpressiveNavRow(
                            title = stringResource(R.string.spoofing_pixel_props_title),
                            summary = stringResource(R.string.spoofing_pixel_props_summary),
                            onClick = {
                                onOpen(
                                    PixelPropsSettings::class.java,
                                    R.string.spoofing_pixel_props_title,
                                )
                            },
                        )
                    }
                }

                // Tensor targets only matter on non-Tensor devices
                if (!isTensor) {
                    ExpressiveGroup(title = stringResource(R.string.spoofing_features_category)) {
                        item {
                            ExpressiveNavRow(
                                title = stringResource(R.string.tensor_spoof_title),
                                summary = stringResource(R.string.tensor_spoof_summary),
                                onClick = {
                                    onOpen(
                                        TensorTargetsSettings::class.java,
                                        R.string.tensor_spoof_title,
                                    )
                                },
                            )
                        }
                    }
                }

                if (photosInstalled || netflixInstalled || snapInstalled) {
                    ExpressiveGroup(title = stringResource(R.string.spoofing_app_specific_category)) {
                        if (photosInstalled) {
                            item {
                                ExpressiveSwitchRow(
                                    titleText = stringResource(R.string.spoofing_photos_title),
                                    summaryText = stringResource(R.string.spoofing_photos_summary),
                                    isChecked = photosSpoof,
                                    onChange = {
                                        photosSpoof = it
                                        Settings.Secure.putInt(
                                            resolver, PI_PHOTOS_SPOOF, if (it) 1 else 0)
                                        onAppSpoofChanged(PHOTOS_PACKAGE)
                                    },
                                )
                            }
                        }
                        if (netflixInstalled) {
                            item {
                                ExpressiveSwitchRow(
                                    titleText = stringResource(R.string.spoofing_netflix_title),
                                    summaryText = if (netflixPerApp) {
                                        stringResource(R.string.spoofing_netflix_per_app)
                                    } else {
                                        stringResource(
                                            R.string.spoofing_netflix_summary,
                                            profileLabel(context, NETFLIX_PROFILE_ID),
                                        )
                                    },
                                    isChecked = netflixSpoof,
                                    isEnabled = !netflixPerApp,
                                    onChange = {
                                        netflixSpoof = it
                                        Settings.Secure.putInt(
                                            resolver, PI_NETFLIX_SPOOF, if (it) 1 else 0)
                                        onAppSpoofChanged(NETFLIX_PACKAGE)
                                    },
                                )
                            }
                        }
                        if (snapInstalled) {
                            item {
                                ExpressiveSwitchRow(
                                    titleText = stringResource(R.string.spoofing_snap_title),
                                    summaryText = stringResource(R.string.spoofing_snap_summary),
                                    isChecked = snapSpoof,
                                    onChange = {
                                        snapSpoof = it
                                        Settings.Secure.putInt(
                                            resolver, PI_SNAPCHAT_SPOOF, if (it) 1 else 0)
                                        onAppSpoofChanged(SNAPCHAT_PACKAGE)
                                    },
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(SettingsSpace.small1))
                ExpressiveActionRow(
                    actions = listOf(
                        ExpressiveAction(
                            text = stringResource(R.string.spoofing_reset_defaults_title),
                            icon = Icons.Rounded.History,
                            onClick = { showResetDialog = true },
                        ),
                    ),
                )
            }
        }
    }
}
