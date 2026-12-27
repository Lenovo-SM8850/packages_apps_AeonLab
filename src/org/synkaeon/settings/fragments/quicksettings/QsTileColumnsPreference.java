/*
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.fragments.quicksettings;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager.NameNotFoundException;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Rect;
import android.provider.Settings;
import android.util.AttributeSet;
import android.util.Log;
import android.view.WindowManager;

import org.synkaeon.settings.preferences.SystemSettingSeekBarPreference;

/**
 * The columns of the Quick Settings grid in one orientation. The default is the count SystemUI has
 * for this screen in that orientation.
 */
public class QsTileColumnsPreference extends SystemSettingSeekBarPreference {

    private static final String TAG = "QsTileColumnsPreference";
    private static final String SYSTEMUI = "com.android.systemui";

    public QsTileColumnsPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        try {
            final int columns = getSystemUiColumns(context,
                    Settings.System.QS_TILES_COLUMNS_LANDSCAPE.equals(getKey()));
            setMax(Math.max(getMax(), columns));
            setDefaultValue(columns);
        } catch (NameNotFoundException | Resources.NotFoundException e) {
            Log.w(TAG, "No default columns in SystemUI", e);
        }
    }

    private static int getSystemUiColumns(Context context, boolean landscape)
            throws NameNotFoundException {
        // The whole screen, which this app can have only a part of.
        final Rect screen = context.getSystemService(WindowManager.class)
                .getMaximumWindowMetrics().getBounds();
        final Configuration config = new Configuration(context.getResources().getConfiguration());
        final float density = config.densityDpi / 160f;
        final int shortSide = Math.round(Math.min(screen.width(), screen.height()) / density);
        final int longSide = Math.round(Math.max(screen.width(), screen.height()) / density);
        config.orientation = landscape
                ? Configuration.ORIENTATION_LANDSCAPE : Configuration.ORIENTATION_PORTRAIT;
        config.screenWidthDp = landscape ? longSide : shortSide;
        config.screenHeightDp = landscape ? shortSide : longSide;
        config.smallestScreenWidthDp = shortSide;
        config.screenLayout = Configuration.reduceScreenLayout(
                Configuration.resetScreenLayout(config.screenLayout), longSide, shortSide);
        final Resources res = context.createPackageContext(SYSTEMUI, 0)
                .createConfigurationContext(config).getResources();
        final boolean split = res.getBoolean(id(res, "config_use_split_notification_shade", "bool"))
                || res.getBoolean(id(res, "force_config_use_split_notification_shade", "bool"));
        return res.getInteger(id(res, split ? "quick_settings_split_shade_num_columns"
                : "quick_settings_infinite_grid_num_columns", "integer"));
    }

    @SuppressLint("DiscouragedApi")
    private static int id(Resources res, String name, String type) {
        return res.getIdentifier(name, type, SYSTEMUI);
    }
}
