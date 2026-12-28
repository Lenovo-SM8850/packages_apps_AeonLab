/*
 * Copyright (C) 2016-2026 crDroid Android Project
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
import android.hardware.display.AmbientDisplayConfiguration;
import android.os.Bundle;
import android.os.UserHandle;
import android.provider.Settings;
import android.view.View;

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

import org.synkaeon.settings.preferences.SecureSettingListPreference;
import org.synkaeon.settings.preferences.SecureSettingSeekBarPreference;
import org.synkaeon.settings.preferences.SecureSettingSwitchPreference;
import org.synkaeon.settings.preferences.colorpicker.SecureSettingColorPickerPreference;
import org.synkaeon.settings.utils.DeviceUtils;

@SearchIndexable
public class PulseSettings extends SettingsPreferenceFragment implements
        Preference.OnPreferenceChangeListener {

    private static final String KEY_PULSE_ENABLED = "lockscreen_pulse_enabled";
    private static final String KEY_PULSE_SHOW_ON_MEDIA_PLAYER = Settings.Secure.PULSE_SHOW_ON_MEDIA_PLAYER;
    private static final String KEY_PULSE_SHOW_ON_AMBIENT = Settings.Secure.PULSE_SHOW_ON_AMBIENT;
    private static final String KEY_PULSE_BASS_HAPTICS = Settings.Secure.PULSE_BASS_HAPTICS;
    private static final String KEY_PULSE_RENDERER = Settings.Secure.PULSE_RENDERER;
    private static final String KEY_PULSE_COLOR = Settings.Secure.PULSE_COLOR;
    private static final String KEY_PULSE_CUSTOM_COLOR = Settings.Secure.PULSE_CUSTOM_COLOR;
    private static final String KEY_PULSE_CAPTURE_MODE = Settings.Secure.PULSE_CAPTURE_MODE;
    private static final String KEY_PULSE_ROUND_OUTPUT = Settings.Secure.PULSE_ROUNDED_BARS;
    private static final String KEY_PULSE_HEIGHT = Settings.Secure.PULSE_HEIGHT_MULTIPLIER;
    private static final String KEY_PULSE_BAR_COUNT = Settings.Secure.PULSE_BAR_COUNT;

    private SecureSettingSwitchPreference mPulseShowOnAmbient;
    private SecureSettingListPreference mPulseRenderer;
    private SecureSettingListPreference mPulseColor;
    private SecureSettingListPreference mPulseBassHaptics;
    private SecureSettingListPreference mPulseCaptureMode;
    private SecureSettingColorPickerPreference mPulseCustomColor;
    private SwitchPreferenceCompat mPulseRoundOutput;
    private SecureSettingSeekBarPreference mPulseHeight;
    private SecureSettingSeekBarPreference mPulseBarCount;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        addPreferencesFromResource(R.xml.pulse_settings);

        // The media player can't show it, and a saved choice of it hides the lock screen one.
        // Using the switch of this page drops that choice.
        findPreference(KEY_PULSE_ENABLED).setOnPreferenceChangeListener((preference, value) -> {
            if (Settings.Secure.getIntForUser(getContentResolver(), KEY_PULSE_SHOW_ON_MEDIA_PLAYER,
                    0, UserHandle.USER_CURRENT) != 0) {
                Settings.Secure.putIntForUser(getContentResolver(), KEY_PULSE_SHOW_ON_MEDIA_PLAYER,
                        0, UserHandle.USER_CURRENT);
            }
            return true;
        });

        mPulseShowOnAmbient = findPreference(KEY_PULSE_SHOW_ON_AMBIENT);
        mPulseRenderer = findPreference(KEY_PULSE_RENDERER);
        mPulseColor = findPreference(KEY_PULSE_COLOR);
        mPulseCustomColor =  findPreference(KEY_PULSE_CUSTOM_COLOR);
        mPulseCaptureMode = findPreference(KEY_PULSE_CAPTURE_MODE);
        mPulseBassHaptics = findPreference(KEY_PULSE_BASS_HAPTICS);
        mPulseRoundOutput = findPreference(KEY_PULSE_ROUND_OUTPUT);
        mPulseHeight = findPreference(KEY_PULSE_HEIGHT);
        mPulseBarCount = findPreference(KEY_PULSE_BAR_COUNT);

        if (mPulseRenderer != null) {
            mPulseRenderer.setOnPreferenceChangeListener(this);
        }

        if (mPulseColor != null) {
            mPulseColor.setOnPreferenceChangeListener(this);
        }

        updatePreferenceVisibility();

        boolean hapticAvailable = DeviceUtils.hasVibrator(getContext());
        if (!hapticAvailable) {
            mPulseBassHaptics.setVisible(false);
        }

        if (mPulseCaptureMode != null) {
            mPulseCaptureMode.setOnPreferenceChangeListener(this);
        }

        if (!new AmbientDisplayConfiguration(getContext()).ambientDisplayAvailable()) {
            mPulseShowOnAmbient.setVisible(false);
        }
    }

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        // Pinned above the list, so the preview stays in view while the options scroll.
        setPinnedHeaderView(R.layout.pulse_preview);
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (preference == mPulseRenderer) {
            String value = (String) newValue;
            updatePreferenceVisibility(
                value, 
                getCurrentColorMode(), 
                getCurrentCaptureMode()
            );
            return true;
        } else if (preference == mPulseColor) {
            String value = (String) newValue;
            updatePreferenceVisibility(
                getCurrentRenderer(), 
                value, 
                getCurrentCaptureMode()
            );
            return true;
        } else if (preference == mPulseCaptureMode) {
            String value = (String) newValue; 
            updatePreferenceVisibility(
                getCurrentRenderer(), 
                getCurrentColorMode(), 
                value
            );
            return true;
        }
        return false;
    }

    private void updatePreferenceVisibility(String rendererValue, String colorValue, 
                                            String captureModeValue) {
        if (captureModeValue != null) {
            setBassHapticPreference(captureModeValue.equals("1"));
        }

        if (rendererValue != null) {
            boolean supportsColoring = false;
            boolean supportsRounding = false;
            boolean heightFixed = false;
            boolean samplesFixed = false;
            switch (rendererValue) {
                case "solid", "waveform" -> {
                    supportsRounding = true;
                    supportsColoring = true;
                }
                case "fading", "matrix", "neon", 
                "sparkle", "minimal", "dotwave" -> {
                    supportsColoring = true;
                }
                case "particle" -> {
                    heightFixed = true;
                    samplesFixed = true;
                    supportsColoring = true;
                }
            }
            mPulseHeight.setVisible(!heightFixed);
            mPulseBarCount.setVisible(!samplesFixed);
            mPulseRoundOutput.setVisible(supportsRounding);
            mPulseColor.setVisible(supportsColoring);
            mPulseCustomColor.setVisible(supportsColoring && "custom".equals(colorValue));
        }
    }

    private void updatePreferenceVisibility() {
        updatePreferenceVisibility(
            getCurrentRenderer(),
            getCurrentColorMode(),
            getCurrentCaptureMode()
        );
    }

    private String getCurrentRenderer() {
        return mPulseRenderer.getValue();
    }

    private String getCurrentColorMode() {
        return mPulseColor.getValue();
    }

    private String getCurrentCaptureMode() {
        return mPulseCaptureMode.getValue();
    }

    private void setBassHapticPreference(boolean amplitudeCapture) {
        boolean enabled = !amplitudeCapture;
        mPulseBassHaptics.setEnabled(enabled);
        if (enabled) {
            mPulseBassHaptics.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());
        } else {
            mPulseBassHaptics.setSummaryProvider(null);
            mPulseBassHaptics.setSummary(R.string.pulse_bass_haptics_disabled_amplitude);
        }
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.AEONLAB;
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.pulse_settings);
}
