/*
 * SPDX-FileCopyrightText: 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.fragments.lockscreen

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.UserHandle
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast

import androidx.preference.Preference

import com.android.settings.R
import com.android.settings.preferences.BasePreferenceFragment
import com.android.settings.search.BaseSearchIndexProvider
import com.android.settingslib.search.SearchIndexable

import org.synkaeon.settings.utils.DeviceUtils
import org.synkaeon.settings.utils.ImageUtils
import org.synkaeon.settings.utils.RelatedLinks

@SearchIndexable
class AodImageSettings : BasePreferenceFragment(R.xml.aod_image_settings) {

    companion object {
        private const val KEY_CUSTOM_AOD_IMAGE_ENABLED = "custom_aod_image_enabled"
        private const val KEY_CUSTOM_AOD_IMAGE = "lockscreen_custom_image"
        private const val CUSTOM_IMAGE_REQUEST_CODE = 1001

        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER =
            object : BaseSearchIndexProvider(R.xml.aod_image_settings) {
                override fun isPageSearchEnabled(context: Context): Boolean =
                    DeviceUtils.isAlwaysOnAvailable(context)
            }
    }

    private var mEnabledPreference: Preference? = null
    private var mCustomImagePreference: Preference? = null

    // BasePreferenceFragment adds the XML in onCreate, after onCreatePreferences has run.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RelatedLinks.update(this)

        mEnabledPreference = findPreference(KEY_CUSTOM_AOD_IMAGE_ENABLED)
        mCustomImagePreference = findPreference(KEY_CUSTOM_AOD_IMAGE)

        updateCustomImagePreference()
    }

    override fun onResume() {
        super.onResume()
        updateCustomImagePreference()
    }

    override fun onPreferenceTreeClick(preference: Preference): Boolean {
        if (preference.key == KEY_CUSTOM_AOD_IMAGE) {
            try {
                val intent = Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
                intent.type = "image/*"
                startActivityForResult(intent, CUSTOM_IMAGE_REQUEST_CODE)
            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    R.string.quick_settings_header_needs_gallery,
                    Toast.LENGTH_LONG
                ).show()
            }
            return true
        }
        return super.onPreferenceTreeClick(preference)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, result: Intent?) {
        super.onActivityResult(requestCode, resultCode, result)
        if (requestCode == CUSTOM_IMAGE_REQUEST_CODE
            && resultCode == Activity.RESULT_OK
            && result != null
        ) {
            val imgUri: Uri? = result.data
            if (imgUri != null) {
                val savedImagePath = ImageUtils.saveImageToInternalStorage(
                    context,
                    imgUri,
                    "lockscreen_aod_image",
                    "LOCKSCREEN_CUSTOM_AOD_IMAGE"
                )
                if (savedImagePath != null) {
                    Settings.System.putStringForUser(
                        requireContext().contentResolver,
                        "custom_aod_image_uri",
                        savedImagePath,
                        UserHandle.USER_CURRENT
                    )
                    mCustomImagePreference?.summary = savedImagePath
                }
            }
        }
    }

    private fun updateCustomImagePreference() {
        val pref = mCustomImagePreference ?: return
        val ctx = context ?: return

        // SystemUI draws the image only along with a custom clock. Disabling the switch
        // also disables the picker, which depends on it.
        val customClock = Settings.Secure.getIntForUser(
            ctx.contentResolver,
            Settings.Secure.LOCK_SCREEN_CUSTOM_CLOCK_STYLE,
            0,
            UserHandle.USER_CURRENT
        ) != 0
        mEnabledPreference?.isEnabled = customClock
        mEnabledPreference?.setSummary(
            if (customClock) R.string.lockscreen_custom_image_summary
            else R.string.lockscreen_custom_clock_required_summary
        )

        val imagePath = Settings.System.getString(ctx.contentResolver, "custom_aod_image_uri")
        pref.summary = if (customClock) {
            imagePath ?: ctx.getString(R.string.lockscreen_custom_image_pick_summary)
        } else {
            null
        }
    }
}
