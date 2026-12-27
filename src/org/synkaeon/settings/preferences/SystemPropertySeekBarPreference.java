/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.preferences;

import android.content.Context;
import android.os.SystemProperties;
import android.util.AttributeSet;

import androidx.preference.PreferenceDataStore;

import com.android.settingslib.development.SystemPropPoker;

/** A slider that keeps its value in the system property named by its key. */
public class SystemPropertySeekBarPreference extends CustomSeekBarPreference {

    public SystemPropertySeekBarPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setPreferenceDataStore(new PreferenceDataStore() {
            @Override
            public int getInt(String key, int defValue) {
                return SystemProperties.getInt(key, defValue);
            }

            @Override
            public void putInt(String key, int value) {
                SystemProperties.set(key, Integer.toString(value));
                SystemPropPoker.getInstance().poke();
            }
        });
    }
}
