/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.fragments.statusbar;

import android.content.Context;
import android.content.pm.PackageManager.NameNotFoundException;
import android.content.res.Resources;
import android.os.Bundle;

import com.android.internal.logging.nano.MetricsProto.MetricsEvent;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;

import lineageos.preference.LineageSystemSettingListPreference;

import org.synkaeon.settings.utils.PreferenceUtils;

@SearchIndexable
public class StatusBarBattery extends SettingsPreferenceFragment {

    private static final String KEY_STYLE = "status_bar_battery_style";
    private static final String KEY_PERCENT = "status_bar_show_battery_percent";
    private static final int STYLE_TEXT = 2;
    private static final String SYSTEMUI_PACKAGE = "com.android.systemui";

    private LineageSystemSettingListPreference mStyle;
    private LineageSystemSettingListPreference mPercent;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.status_bar_battery);

        mStyle = findPreference(KEY_STYLE);
        mPercent = findPreference(KEY_PERCENT);
        mStyle.setOnPreferenceChangeListener((preference, newValue) -> {
            updatePercent(Integer.parseInt((String) newValue));
            return true;
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        updateStyle();
        PreferenceUtils.reloadCustomPrimarySwitches(getPreferenceScreen());
    }

    private void updateStyle() {
        if (isIconThemeApplied(requireContext())) {
            mStyle.setEnabled(false);
            mStyle.setSummary(R.string.status_bar_battery_style_themed);
        } else if (!mStyle.isEnabled()) {
            mStyle.setEnabled(true);
            // An empty summary makes the preference follow its value again
            mStyle.setSummary("");
            mStyle.setValue(mStyle.getValue());
        }
        updatePercent(mStyle.getIntValue(0));
    }

    /** The text style is the percentage itself, unless an icon theme replaces it. */
    private void updatePercent(int style) {
        if (style == STYLE_TEXT && mStyle.isEnabled()) {
            mPercent.setEnabled(false);
            mPercent.setSummary(R.string.status_bar_battery_percent_unavailable);
        } else if (!mPercent.isEnabled()) {
            mPercent.setEnabled(true);
            mPercent.setSummary("");
            mPercent.setValue(mPercent.getValue());
        }
    }

    /** The check SystemUI makes before it draws the themed icon instead of the picked style. */
    private static boolean isIconThemeApplied(Context context) {
        try {
            Resources res = context.getPackageManager()
                    .getResourcesForApplication(SYSTEMUI_PACKAGE);
            int id = res.getIdentifier(
                    "config_batteryOverrideStyle", "integer", SYSTEMUI_PACKAGE);
            return res.getInteger(id) >= 0;
        } catch (NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public int getMetricsCategory() {
        return MetricsEvent.AEONLAB;
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.status_bar_battery);
}
