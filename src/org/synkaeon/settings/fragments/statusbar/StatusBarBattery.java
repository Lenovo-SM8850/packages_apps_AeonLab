/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.fragments.statusbar;

import android.content.Context;
import android.content.om.OverlayInfo;
import android.content.pm.PackageManager;
import android.content.pm.PackageManager.NameNotFoundException;
import android.content.res.Resources;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;

import androidx.preference.Preference;

import com.android.internal.logging.nano.MetricsProto.MetricsEvent;
import com.android.internal.util.synkaeon.ThemeUtils;
import com.android.settings.R;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;

import lineageos.preference.LineageSystemSettingListPreference;

import org.synkaeon.settings.fragments.TilePageFragment;
import org.synkaeon.settings.utils.PreferenceUtils;

@SearchIndexable
public class StatusBarBattery extends TilePageFragment {

    private static final String KEY_STYLE = "status_bar_battery_style";
    private static final String KEY_PERCENT = "status_bar_show_battery_percent";
    private static final String KEY_BATTERY_THEME = "status_bar_battery_theme";
    private static final String CATEGORY_BATTERY_STYLE =
            "android.theme.customization.battery_style";
    private static final int STYLE_TEXT = 2;
    private static final String SYSTEMUI_PACKAGE = "com.android.systemui";

    private LineageSystemSettingListPreference mStyle;
    private LineageSystemSettingListPreference mPercent;
    private Preference mBatteryTheme;

    private final StatusBarPreview mPreview =
            new StatusBarPreview(this, StatusBarPreviewView.BATTERY_SCENES);

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.status_bar_battery);

        mStyle = findPreference(KEY_STYLE);
        mPercent = findPreference(KEY_PERCENT);
        mBatteryTheme = findPreference(KEY_BATTERY_THEME);
        mStyle.setOnPreferenceChangeListener((preference, newValue) -> {
            updatePercent(Integer.parseInt((String) newValue));
            return true;
        });
        updateBatteryThemeSummary();
    }

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mPreview.onViewCreated(savedInstanceState);
    }

    @Override
    public void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        mPreview.onSaveInstanceState(outState);
    }

    @Override
    public void onDestroyView() {
        mPreview.onDestroyView();
        super.onDestroyView();
    }

    @Override
    public void onResume() {
        super.onResume();
        updateStyle();
        updateBatteryThemeSummary();
        PreferenceUtils.reloadCustomPrimarySwitches(getPreferenceScreen());
    }

    private void updateBatteryThemeSummary() {
        if (mBatteryTheme == null) return;
        final Context context = requireContext();
        final String pkg = ThemeUtils.getInstance(context)
                .getOverlayInfos(CATEGORY_BATTERY_STYLE, SYSTEMUI_PACKAGE).stream()
                .filter(OverlayInfo::isEnabled)
                .map(info -> info.packageName)
                .findFirst()
                .orElse(null);
        if (pkg == null) {
            mBatteryTheme.setSummary(
                    isIconThemeApplied(context) ? null : getString(R.string.default_value));
            return;
        }
        final PackageManager pm = context.getPackageManager();
        try {
            final CharSequence label = pm.getApplicationInfo(pkg, 0).loadLabel(pm);
            mBatteryTheme.setSummary(TextUtils.isEmpty(label) ? null : label);
        } catch (NameNotFoundException e) {
            mBatteryTheme.setSummary(null);
        }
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
    static boolean isIconThemeApplied(Context context) {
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
