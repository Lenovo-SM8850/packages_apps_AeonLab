/*
 * Copyright (C) 2016-2025 crDroid Android Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.synkaeon.settings.fragments.lockscreen;

import android.content.Context;
import android.content.ContentResolver;
import android.database.ContentObserver;
import android.hardware.display.AmbientDisplayConfiguration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.provider.Settings;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.Preference.OnPreferenceChangeListener;
import androidx.preference.SwitchPreferenceCompat;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;

import java.util.List;

@SearchIndexable
public class MediaArtSettings extends SettingsPreferenceFragment implements
        Preference.OnPreferenceChangeListener {

    private static final String KEY_MEDIA_ART_FILTER = "ls_media_art_filter";
    private static final String KEY_PIXEL_SIZE = "ls_media_art_pixel_size";
    private static final String KEY_BLUR_LEVEL = "ls_media_art_blur_level";
    private static final String KEY_AOD = "ls_media_art_aod_enabled";
    private static final String KEY_AOD_DIM_LEVEL = "ls_media_art_aod_dim_level";
    private static final int FILTER_BLUR = 1;
    private static final int FILTER_GRAYSCALE_BLUR = 6;
    private static final int FILTER_PIXELATION = 7;

    private ListPreference mMediaArtFilter;
    private Preference mPixelSize;
    private Preference mBlurLevel;

    private ContentObserver mMediaFilterObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override
        public void onChange(boolean selfChange) {
            updateFilterRows();
        }
    };

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        addPreferencesFromResource(R.xml.media_art_settings);

        final Context context = getContext();
        final ContentResolver resolver = context.getContentResolver();

        mMediaArtFilter = (ListPreference) findPreference(KEY_MEDIA_ART_FILTER);
        mPixelSize = findPreference(KEY_PIXEL_SIZE);
        mBlurLevel = findPreference(KEY_BLUR_LEVEL);

        if (!hasAmbientDisplay(context)) {
            findPreference(KEY_AOD).setVisible(false);
            findPreference(KEY_AOD_DIM_LEVEL).setVisible(false);
        }

        if (mMediaArtFilter != null) {
            mMediaArtFilter.setOnPreferenceChangeListener(this);
        }

        updateFilterRows();

        if (resolver != null) {
            resolver.registerContentObserver(
                Settings.System.getUriFor(Settings.System.LS_MEDIA_ART_FILTER),
                false,
                mMediaFilterObserver,
                UserHandle.USER_CURRENT
            );
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        updateFilterRows();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        Context context = getContext();
        if (context != null && context.getContentResolver() != null) {
            context.getContentResolver().unregisterContentObserver(mMediaFilterObserver);
        }
    }

    private static boolean hasAmbientDisplay(Context context) {
        return new AmbientDisplayConfiguration(context).ambientDisplayAvailable();
    }

    private void updateFilterRows() {
        Context context = getContext();
        if (context == null) return;

        updateFilterRows(getFilter(context));
    }

    private static int getFilter(Context context) {
        return Settings.System.getIntForUser(context.getContentResolver(),
                Settings.System.LS_MEDIA_ART_FILTER, 0, UserHandle.USER_CURRENT);
    }

    private static boolean usesPixelSize(int filter) {
        return filter == FILTER_PIXELATION;
    }

    private static boolean usesBlurLevel(int filter) {
        return filter == FILTER_BLUR || filter == FILTER_GRAYSCALE_BLUR;
    }

    private void updateFilterRows(int filter) {
        mPixelSize.setVisible(usesPixelSize(filter));
        mBlurLevel.setVisible(usesBlurLevel(filter));
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (preference == mMediaArtFilter) {
            updateFilterRows(Integer.parseInt((String) newValue));
            return true;
        }
        return false;
    }

    @Override
    public boolean onPreferenceTreeClick(Preference preference) {
        return super.onPreferenceTreeClick(preference);
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.AEONLAB;
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.media_art_settings) {

                @Override
                public List<String> getNonIndexableKeys(Context context) {
                    final List<String> keys = super.getNonIndexableKeys(context);
                    if (!hasAmbientDisplay(context)) {
                        keys.add(KEY_AOD);
                        keys.add(KEY_AOD_DIM_LEVEL);
                    }
                    final int filter = getFilter(context);
                    if (!usesPixelSize(filter)) {
                        keys.add(KEY_PIXEL_SIZE);
                    }
                    if (!usesBlurLevel(filter)) {
                        keys.add(KEY_BLUR_LEVEL);
                    }
                    return keys;
                }
            };
}
