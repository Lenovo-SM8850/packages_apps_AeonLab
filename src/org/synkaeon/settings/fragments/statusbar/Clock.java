/*
 * Copyright (C) 2016-2025 crDroid Android Project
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

package org.synkaeon.settings.fragments.statusbar;

import android.content.ContentResolver;
import android.content.Context;
import android.os.Bundle;
import android.os.UserHandle;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.view.Menu;
import android.view.View;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;
import androidx.preference.Preference.OnPreferenceChangeListener;

import com.android.internal.logging.nano.MetricsProto.MetricsEvent;
import com.android.settings.R;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settingslib.search.SearchIndexable;

import java.util.Arrays;
import java.util.Date;

import lineageos.preference.LineageSystemSettingListPreference;
import lineageos.providers.LineageSettings;

import org.synkaeon.settings.preferences.ExpressiveDialogs;
import org.synkaeon.settings.preferences.SystemSettingListPreference;
import org.synkaeon.settings.preferences.SystemSettingSeekBarPreference;
import org.synkaeon.settings.preferences.colorpicker.SystemSettingColorPickerPreference;
import org.synkaeon.settings.utils.DeviceUtils;

@SearchIndexable
public class Clock extends SettingsPreferenceFragment
            implements Preference.OnPreferenceChangeListener {

    private static final String TAG = "Clock";

    private static final String KEY_CLOCK_CHIP = "statusbar_clock_chip";
    private static final String STATUS_BAR_CLOCK_STYLE = "status_bar_clock";
    private static final String STATUS_BAR_CLOCK_AUTO_HIDE = "status_bar_clock_auto_hide";
    private static final String CLOCK_POSITION_LEFT = "2";
    // Written by the status bar tuner of SystemUI
    private static final String ICON_HIDE_LIST = "icon_blacklist";
    private static final String CLOCK_SLOT = "clock";
    private static final String STATUS_BAR_AM_PM = "status_bar_am_pm";
    private static final String CLOCK_DATE_DISPLAY = "status_bar_clock_date_display";
    private static final String CLOCK_DATE_POSITION = "status_bar_clock_date_position";
    private static final String CLOCK_DATE_STYLE = "status_bar_clock_date_style";
    private static final String CLOCK_DATE_FORMAT = "status_bar_clock_date_format";

    private static final int CLOCK_DATE_STYLE_LOWERCASE = 1;
    private static final int CLOCK_DATE_STYLE_UPPERCASE = 2;
    private static final int CUSTOM_CLOCK_DATE_FORMAT_INDEX = 18;

    private static final String KEY_CLOCK_CHIP_GRADIENT_COLOR_MODE =
            "statusbar_clock_chip_gradient_color_mode";
    private static final String KEY_CLOCK_CHIP_GRADIENT_START_COLOR =
            "statusbar_clock_chip_gradient_start_color";
    private static final String KEY_CLOCK_CHIP_GRADIENT_END_COLOR =
            "statusbar_clock_chip_gradient_end_color";
    private static final String KEY_CLOCK_CHIP_GRADIENT_ANGLE =
            "statusbar_clock_chip_gradient_angle";
    private static final String KEY_CLOCK_CHIP_GRADIENT_MASK_TEXT =
            "statusbar_clock_chip_gradient_mask_text";

    private static final int CLOCK_CHIP_STYLE_CUSTOM_GRADIENT = 13;
    private static final int CLOCK_CHIP_GRADIENT_COLOR_MODE_CUSTOM = 1;

    private LineageSystemSettingListPreference mStatusBarAmPm;
    private SystemSettingListPreference mClockDateDisplay;
    private SystemSettingListPreference mClockDatePosition;
    private SystemSettingListPreference mClockDateStyle;
    private ListPreference mClockDateFormat;
    private LineageSystemSettingListPreference mStatusBarClock;

    private Preference mClockChip;
    private SystemSettingListPreference mClockChipGradientColorMode;
    private SystemSettingColorPickerPreference mClockChipGradientStartColor;
    private SystemSettingColorPickerPreference mClockChipGradientEndColor;
    private SystemSettingSeekBarPreference mClockChipGradientAngle;
    private Preference mClockChipGradientMaskText;

    private final StatusBarPreview mPreview = new StatusBarPreview(this);

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        addPreferencesFromResource(R.xml.status_bar_clock);

        mStatusBarClock = findPreference(STATUS_BAR_CLOCK_STYLE);
        mStatusBarClock.setOnPreferenceChangeListener((preference, newValue) -> {
            // Follows the value again after a center that could not be shown.
            preference.setSummary("%s");
            return true;
        });

        mClockChip = findPreference(KEY_CLOCK_CHIP);

        mClockChipGradientColorMode = (SystemSettingListPreference)
                findPreference(KEY_CLOCK_CHIP_GRADIENT_COLOR_MODE);
        mClockChipGradientColorMode.setOnPreferenceChangeListener(this);

        mClockChipGradientStartColor = (SystemSettingColorPickerPreference)
                findPreference(KEY_CLOCK_CHIP_GRADIENT_START_COLOR);
        mClockChipGradientEndColor = (SystemSettingColorPickerPreference)
                findPreference(KEY_CLOCK_CHIP_GRADIENT_END_COLOR);

        mClockChipGradientAngle = (SystemSettingSeekBarPreference)
                findPreference(KEY_CLOCK_CHIP_GRADIENT_ANGLE);
        mClockChipGradientAngle.setOnPreferenceChangeListener(this);

        mClockChipGradientMaskText = findPreference(KEY_CLOCK_CHIP_GRADIENT_MASK_TEXT);
        mClockChipGradientMaskText.setOnPreferenceChangeListener(this);

        mStatusBarAmPm =
                (LineageSystemSettingListPreference) findPreference(STATUS_BAR_AM_PM);

        mClockDateDisplay = (SystemSettingListPreference) findPreference(CLOCK_DATE_DISPLAY);
        mClockDateDisplay.setOnPreferenceChangeListener(this);

        mClockDatePosition = (SystemSettingListPreference) findPreference(CLOCK_DATE_POSITION);
        mClockDatePosition.setOnPreferenceChangeListener(this);

        mClockDateStyle = (SystemSettingListPreference) findPreference(CLOCK_DATE_STYLE);
        mClockDateStyle.setOnPreferenceChangeListener(this);

        mClockDateFormat = (ListPreference) findPreference(CLOCK_DATE_FORMAT);
        if (mClockDateFormat.getValue() == null) {
            mClockDateFormat.setValue("EEE");
        }
        mClockDateFormat.setOnPreferenceChangeListener(this);
    }

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mPreview.onViewCreated(savedInstanceState);
    }

    @Override
    public void onDestroyView() {
        mPreview.onDestroyView();
        super.onDestroyView();
    }

    @Override
    public void onResume() {
        super.onResume();
        updateClockPosition();
        updateClockChipSummary();
        updateClockChipGradientPrefsVisibility(getClockChipStyle(),
                getClockChipGradientColorMode());

        final boolean is24Hour = DateFormat.is24HourFormat(getActivity());
        mStatusBarAmPm.setEnabled(!is24Hour);
        mStatusBarAmPm.setSummary(is24Hour ? getString(R.string.status_bar_am_pm_info) : "%s");

        parseClockDateFormats();
        updateDatePrefs(Settings.System.getIntForUser(getActivity().getContentResolver(),
                Settings.System.STATUS_BAR_CLOCK_DATE_DISPLAY, 0, UserHandle.USER_CURRENT));
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
      ContentResolver resolver = getActivity().getContentResolver();
      if (preference == mClockChip) {
            if (!(newValue instanceof Integer)) {
                return false;
            }
            int style = (Integer) newValue;
            updateClockChipGradientPrefsVisibility(style, getClockChipGradientColorMode());
            updateClockChipSummary(style);
            return true;
        } else if (preference == mClockChipGradientColorMode) {
            Integer mode = parseIntegerValue(newValue);
            if (mode == null) {
                return false;
            }
            updateClockChipGradientPrefsVisibility(getClockChipStyle(), mode);
            return true;
        } else if (preference == mClockChipGradientAngle) {
            int angle = (int) newValue;
            Settings.System.putIntForUser(
                    resolver,
                    Settings.System.STATUSBAR_CLOCK_CHIP_GRADIENT_ANGLE,
                    angle,
                    UserHandle.USER_CURRENT);
            return true;
        } else if (preference == mClockChipGradientMaskText) {
            Integer value = parseIntegerValue(newValue);
            if (value == null) {
                return false;
            }
            Settings.System.putIntForUser(
                    resolver,
                    KEY_CLOCK_CHIP_GRADIENT_MASK_TEXT,
                    value,
                    UserHandle.USER_CURRENT);
            return true;
        } else if (preference == mClockDateDisplay) {
          int val = Integer.parseInt((String) newValue);
          updateDatePrefs(val);
          return true;
        } else if (preference == mClockDatePosition) {
            parseClockDateFormats();
            return true;
      } else if (preference == mClockDateStyle) {
          parseClockDateFormats();
          return true;
      } else if (preference == mClockDateFormat) {
          int index = mClockDateFormat.findIndexOfValue((String) newValue);

          if (index == CUSTOM_CLOCK_DATE_FORMAT_INDEX) {
              String oldText = Settings.System.getString(
                  resolver,
                  Settings.System.STATUS_BAR_CLOCK_DATE_FORMAT);
              ExpressiveDialogs.showTextInputDialog(
                  getActivity(),
                  getString(R.string.status_bar_date_string_edittext_title),
                  getString(R.string.status_bar_date_string_edittext_summary),
                  oldText,
                  getString(R.string.menu_save),
                  getString(R.string.menu_cancel),
                  false,
                  value -> Settings.System.putString(resolver,
                      Settings.System.STATUS_BAR_CLOCK_DATE_FORMAT, value));
          } else {
              if ((String) newValue != null) {
                  Settings.System.putString(resolver,
                      Settings.System.STATUS_BAR_CLOCK_DATE_FORMAT, (String) newValue);
              }
          }
          return true;
      }
      return false;
    }

    private void parseClockDateFormats() {
        String[] dateEntries = getResources().getStringArray(
                R.array.status_bar_date_format_entries_values);
        CharSequence parsedDateEntries[];
        parsedDateEntries = new String[dateEntries.length];
        Date now = new Date();

        int lastEntry = dateEntries.length - 1;
        int dateFormat = Settings.System.getIntForUser(getActivity()
                .getContentResolver(), Settings.System.STATUS_BAR_CLOCK_DATE_STYLE, 0, UserHandle.USER_CURRENT);
        for (int i = 0; i < dateEntries.length; i++) {
            if (i == lastEntry) {
                parsedDateEntries[i] = dateEntries[i];
            } else {
                String newDate;
                CharSequence dateString = DateFormat.format(dateEntries[i], now);
                if (dateFormat == CLOCK_DATE_STYLE_LOWERCASE) {
                    newDate = dateString.toString().toLowerCase();
                } else if (dateFormat == CLOCK_DATE_STYLE_UPPERCASE) {
                    newDate = dateString.toString().toUpperCase();
                } else {
                    newDate = dateString.toString();
                }

                parsedDateEntries[i] = newDate;
            }
        }
        mClockDateFormat.setEntries(parsedDateEntries);
    }

    private void updateClockPosition() {
        final Context context = getContext();
        final boolean rtl = getResources().getConfiguration().getLayoutDirection()
                == View.LAYOUT_DIRECTION_RTL;
        // The cutout and the island take the center, and SystemUI moves the clock to the start.
        if (DeviceUtils.hasCenteredCutout(context)
                || DynamicIslandChoice.Companion.get(context) == DynamicIslandChoice.ISLAND) {
            mStatusBarClock.setEntries(rtl ? R.array.status_bar_clock_position_entries_notch_rtl
                    : R.array.status_bar_clock_position_entries_notch);
            mStatusBarClock.setEntryValues(rtl ? R.array.status_bar_clock_position_values_notch_rtl
                    : R.array.status_bar_clock_position_values_notch);
        } else {
            mStatusBarClock.setEntries(rtl ? R.array.status_bar_clock_position_entries_rtl
                    : R.array.status_bar_clock_position_entries);
            mStatusBarClock.setEntryValues(rtl ? R.array.status_bar_clock_position_values_rtl
                    : R.array.status_bar_clock_position_values);
        }

        final String hidden = Settings.Secure.getStringForUser(context.getContentResolver(),
                ICON_HIDE_LIST, UserHandle.USER_CURRENT);
        final boolean shown =
                hidden == null || !Arrays.asList(hidden.split(",")).contains(CLOCK_SLOT);
        mStatusBarClock.setEnabled(shown);
        if (!shown) {
            mStatusBarClock.setSummary(R.string.status_bar_clock_unavailable);
        } else if (mStatusBarClock.getEntry() == null) {
            mStatusBarClock.setSummary(mStatusBarClock.getEntries()[
                    mStatusBarClock.findIndexOfValue(CLOCK_POSITION_LEFT)]);
        } else {
            mStatusBarClock.setSummary("%s");
        }
        final Preference autoHide = findPreference(STATUS_BAR_CLOCK_AUTO_HIDE);
        autoHide.setEnabled(shown);
        autoHide.setSummary(shown ? R.string.status_bar_clock_auto_hide_summary
                : R.string.status_bar_clock_unavailable);
    }

    private void updateDatePrefs(int dateDisplay) {
        mClockDatePosition.setEnabled(dateDisplay > 0);
        mClockDateStyle.setEnabled(dateDisplay > 0);
        mClockDateFormat.setEnabled(dateDisplay > 0);
    }

    private static Integer parseIntegerValue(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return Integer.valueOf(String.valueOf(value));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private int getClockChipStyle() {
        return Settings.System.getIntForUser(
                requireContext().getContentResolver(),
                Settings.System.STATUSBAR_CLOCK_CHIP,
                0,
                UserHandle.USER_CURRENT);
    }

    private int getClockChipGradientColorMode() {
        return Settings.System.getIntForUser(
                requireContext().getContentResolver(),
                Settings.System.STATUSBAR_CLOCK_CHIP_GRADIENT_COLOR_MODE,
                0,
                UserHandle.USER_CURRENT);
    }

    // The picked colors only matter in custom mode, so hide them otherwise.
    private void updateClockChipGradientPrefsVisibility(int chipStyle, int colorMode) {
        boolean isGradient = (chipStyle == CLOCK_CHIP_STYLE_CUSTOM_GRADIENT);
        boolean isCustomColors = isGradient
                && colorMode == CLOCK_CHIP_GRADIENT_COLOR_MODE_CUSTOM;
        if (mClockChipGradientColorMode != null) {
            mClockChipGradientColorMode.setVisible(isGradient);
        }
        if (mClockChipGradientStartColor != null) {
            mClockChipGradientStartColor.setVisible(isCustomColors);
        }
        if (mClockChipGradientEndColor != null) {
            mClockChipGradientEndColor.setVisible(isCustomColors);
        }
        if (mClockChipGradientAngle != null) {
            mClockChipGradientAngle.setVisible(isGradient);
        }
        if (mClockChipGradientMaskText != null) {
            mClockChipGradientMaskText.setVisible(isGradient);
        }
    }

    private void updateClockChipSummary() {
        int index = Settings.System.getIntForUser(
                requireContext().getContentResolver(),
                Settings.System.STATUSBAR_CLOCK_CHIP,
                0, UserHandle.USER_CURRENT);
        updateClockChipSummary(index);
    }

    private void updateClockChipSummary(int index) {
        if (mClockChip == null) return;
        String[] labels = getResources().getStringArray(R.array.statusbar_clock_chip_labels);
        if (index == 0 || labels.length == 0) {
            mClockChip.setSummary(R.string.gesture_setting_off);
            return;
        }
        String label = (index >= 0 && index < labels.length) ? labels[index] : labels[0];
        mClockChip.setSummary(getString(R.string.gesture_setting_on) + " / " + label);
    }

    @Override
    public int getMetricsCategory() {
        return MetricsEvent.AEONLAB;
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
        new BaseSearchIndexProvider(R.xml.status_bar_clock);
}
