/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.fragments.statusbar

import android.content.Context
import android.os.UserHandle
import android.provider.Settings

/**
 * Which live event feature is on. Each has a key of its own, so restored data can have both on:
 * the island wins then, here and in SystemUI.
 */
enum class DynamicIslandChoice {
    OFF,
    ISLAND,
    BAR;

    companion object {
        fun get(context: Context): DynamicIslandChoice {
            val resolver = context.contentResolver
            val island = Settings.System.getIntForUser(
                resolver, Settings.System.STATUS_BAR_SHOW_DYNAMIC_ISLAND, 0, UserHandle.USER_CURRENT
            ) != 0
            val bar = Settings.Secure.getIntForUser(
                resolver, Settings.Secure.AX_DYNAMIC_BAR_ENABLED, 0, UserHandle.USER_CURRENT
            ) == 1
            return if (island) ISLAND else if (bar) BAR else OFF
        }

        fun set(context: Context, choice: DynamicIslandChoice) {
            val resolver = context.contentResolver
            Settings.System.putIntForUser(
                resolver, Settings.System.STATUS_BAR_SHOW_DYNAMIC_ISLAND,
                if (choice == ISLAND) 1 else 0, UserHandle.USER_CURRENT
            )
            Settings.Secure.putIntForUser(
                resolver, Settings.Secure.AX_DYNAMIC_BAR_ENABLED,
                if (choice == BAR) 1 else 0, UserHandle.USER_CURRENT
            )
        }
    }
}
