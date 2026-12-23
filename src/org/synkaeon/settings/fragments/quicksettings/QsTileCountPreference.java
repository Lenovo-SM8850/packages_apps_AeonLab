/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.fragments.quicksettings;

import android.content.ContentResolver;
import android.content.Context;
import android.util.AttributeSet;

import org.synkaeon.settings.preferences.SystemSettingSeekBarPreference;
import org.synkaeon.settings.preferences.SystemSettingsStore;

/**
 * A count of the Quick Settings grid whose default depends on the device or the style. The slider
 * stores the count it starts with on its own, which is left out here, so that SystemUI keeps its
 * default until the user picks a count.
 */
public class QsTileCountPreference extends SystemSettingSeekBarPreference {

    private boolean mStarting;

    public QsTileCountPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        final ContentResolver resolver = context.getContentResolver();
        setPreferenceDataStore(new SystemSettingsStore(resolver) {
            @Override
            public void putInt(String name, int value) {
                if (!mStarting) super.putInt(name, value);
            }
        });
    }

    @Override
    protected void onSetInitialValue(Object defaultValue) {
        mStarting = true;
        super.onSetInitialValue(defaultValue);
        mStarting = false;
    }
}
