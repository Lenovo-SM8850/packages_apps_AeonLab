/*
 * Copyright (C) 2024-2025 crDroid Android Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.synkaeon.settings.fragments.quicksettings;

import org.synkaeon.settings.preferences.CustomSeekBarPreference;
import org.synkaeon.settings.preferences.PageHeroPreference;
import android.content.ContentResolver;
import android.content.Context;
import android.os.Bundle;
import android.os.UserHandle;
import android.provider.Settings;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;

import java.util.Collections;
import java.util.List;

import org.synkaeon.settings.preferences.SystemSettingSeekBarPreference;
import org.synkaeon.settings.utils.RelatedLinks;

import org.json.JSONObject;

@SearchIndexable
public class LayoutSettings extends SettingsPreferenceFragment {

    public static final String TAG = "LayoutSettings";

    private static final String KEY_HERO = "qs_layout_hero";
    private static final String KEY_COLUMNS = "qs_tiles_columns";
    private static final String KEY_ROWS = "qs_tiles_rows";
    private static final String KEY_COLUMNS_LANDSCAPE = "qs_tiles_columns_landscape";
    private static final String KEY_ROWS_LANDSCAPE = "qs_tiles_rows_landscape";

    /** The counts of the AOSP grid. The modular panel styles have a layout of their own. */
    private static final String[] AOSP_GRID_KEYS = {
            "qs_tiles_columns", "qs_tiles_columns_landscape", "qqs_tiles_rows"};

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.qs_layout_settings);
        RelatedLinks.update(this);
        for (String key : new String[] {
                KEY_COLUMNS, KEY_ROWS, KEY_COLUMNS_LANDSCAPE, KEY_ROWS_LANDSCAPE}) {
            findPreference(key).setOnPreferenceChangeListener((preference, value) -> {
                showLayout(preference.getKey(), (Integer) value);
                return true;
            });
        }
        // The sliders read their values when they are attached to the page.
        showLayout(null, 0);
    }

    /** {@code changed} is the slider that is about to take {@code value}. */
    private void showLayout(String changed, int value) {
        final PageHeroPreference hero = findPreference(KEY_HERO);
        hero.setValue(getLayoutSize(KEY_COLUMNS, KEY_ROWS, changed, value));
        hero.setSecondValue(getString(R.string.qs_layout_hero_landscape),
                getLayoutSize(KEY_COLUMNS_LANDSCAPE, KEY_ROWS_LANDSCAPE, changed, value));
    }

    private String getLayoutSize(String columnsKey, String rowsKey, String changed, int value) {
        final CustomSeekBarPreference columns = findPreference(columnsKey);
        final CustomSeekBarPreference rows = findPreference(rowsKey);
        return getString(R.string.qs_layout_hero_value,
                columnsKey.equals(changed) ? value : columns.getValue(),
                rowsKey.equals(changed) ? value : rows.getValue());
    }

    @Override
    public void onResume() {
        super.onResume();
        final boolean visible = usesAospGrid(getContext());
        // It shows the columns, which only this grid has.
        findPreference(KEY_HERO).setVisible(visible);
        for (String key : AOSP_GRID_KEYS) {
            findPreference(key).setVisible(visible);
        }

        // The Quick Settings editor has columns and rows of its own for the Remix style.
        final JSONObject tweaks = QsPanelState.getRemixTweaks(getContext());
        final int columnsReason = tweaks != null && tweaks.has("columns")
                ? R.string.quick_settings_set_in_editor : 0;
        final int rowsReason = tweaks != null
                && (tweaks.optBoolean("scroll") || tweaks.has("rowsPerPage"))
                ? R.string.quick_settings_set_in_editor : 0;
        setUnavailable("qs_tiles_columns", columnsReason);
        setUnavailable("qs_tiles_columns_landscape", columnsReason);
        setUnavailable("qs_tiles_rows", rowsReason);
        setUnavailable("qs_tiles_rows_landscape", rowsReason);
        setUnavailable("qqs_tiles_rows", QsPanelState.isDualShade(getContext())
                ? R.string.shade_layout_quick_pulldown_unavailable : 0);
    }

    private void setUnavailable(String key, int reason) {
        final SystemSettingSeekBarPreference pref = findPreference(key);
        pref.setEnabled(reason == 0);
        pref.setSummary(reason == 0 ? null : getText(reason));
    }

    static boolean usesAospGrid(Context context) {
        switch (Settings.System.getIntForUser(context.getContentResolver(),
                Settings.System.QS_PANEL_STYLE, QsPanelStyleSettings.PANEL_STYLE_AOSP,
                UserHandle.USER_CURRENT)) {
            case QsPanelStyleSettings.PANEL_STYLE_COLOROS:
            case QsPanelStyleSettings.PANEL_STYLE_NOTHINGOS:
            case QsPanelStyleSettings.PANEL_STYLE_MYUI:
            case QsPanelStyleSettings.PANEL_STYLE_HARMONY:
            case QsPanelStyleSettings.PANEL_STYLE_ONEUI:
                return false;
            default:
                return true;
        }
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.AEONLAB;
    }

    /**
     * For search
     */
    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.qs_layout_settings) {

                @Override
                public List<String> getNonIndexableKeys(Context context) {
                    final List<String> keys = super.getNonIndexableKeys(context);
                    if (!usesAospGrid(context)) {
                        Collections.addAll(keys, AOSP_GRID_KEYS);
                    }
                    return keys;
                }
            };
}
