/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.utils

import android.content.Context

import com.android.settings.R
import com.android.settings.display.CustomizableLockScreenUtils

object WallpaperAppUtils {

    @JvmStatic
    fun open(context: Context) {
        val intent = CustomizableLockScreenUtils.newIntent()
        intent.setPackage(context.getString(R.string.config_wallpaper_picker_package))
        if (intent.resolveActivity(context.packageManager) == null) {
            intent.setPackage(null)
        }
        context.startActivity(intent)
    }
}
