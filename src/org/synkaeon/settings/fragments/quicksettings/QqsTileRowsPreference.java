/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.fragments.quicksettings;

import android.content.Context;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.AttributeSet;

import org.synkaeon.settings.preferences.SystemSettingSeekBarPreference;

/** The rows of the collapsed Quick Settings, which are fewer by default with the One UI style. */
public class QqsTileRowsPreference extends SystemSettingSeekBarPreference {

    private static final int PANEL_STYLE_ONEUI = 7;
    private static final int ONEUI_ROWS = 1;

    public QqsTileRowsPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        final int style = Settings.System.getIntForUser(context.getContentResolver(),
                Settings.System.QS_PANEL_STYLE, 0, UserHandle.USER_CURRENT);
        if (style == PANEL_STYLE_ONEUI) {
            setDefaultValue(ONEUI_ROWS);
        }
    }
}
