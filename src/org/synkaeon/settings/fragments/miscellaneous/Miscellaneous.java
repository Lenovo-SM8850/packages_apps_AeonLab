/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.fragments.miscellaneous;

import android.os.Bundle;

import com.android.internal.logging.nano.MetricsProto.MetricsEvent;
import com.android.settings.R;

import org.synkaeon.settings.fragments.TilePageFragment;
import org.synkaeon.settings.utils.TelephonyUtils;

public class Miscellaneous extends TilePageFragment {

    private static final String KEY_DISABLE_FLASH_SMS = "disable_flash_sms";

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.synkaeon_settings_miscellaneous);

        if (!TelephonyUtils.isSmsCapable(getContext())) {
            removePreference(KEY_DISABLE_FLASH_SMS);
        }
    }

    @Override
    public int getMetricsCategory() {
        return MetricsEvent.AEONLAB;
    }
}
