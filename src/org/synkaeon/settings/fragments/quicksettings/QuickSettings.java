/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.fragments.quicksettings;

import android.app.KeyguardManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.res.Resources;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.provider.Settings;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.Preference.OnPreferenceChangeListener;
import androidx.preference.PreferenceCategory;
import androidx.preference.SwitchPreferenceCompat;

import com.android.internal.logging.nano.MetricsProto.MetricsEvent;

import com.android.settings.R;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settings.system.ShadePanelsPreferenceController;
import com.android.settingslib.search.SearchIndexable;

import java.util.List;

import lineageos.providers.LineageSettings;

import org.synkaeon.settings.fragments.TilePageFragment;
import org.synkaeon.settings.preferences.MediaSeekBarStylePreference;
import org.synkaeon.settings.preferences.SecureSettingListPreference;
import org.synkaeon.settings.preferences.SystemSettingListPreference;
import org.synkaeon.settings.utils.DeviceUtils;
import org.synkaeon.settings.utils.PreferenceUtils;
import org.synkaeon.settings.utils.SystemUtils;

import org.json.JSONObject;

@SearchIndexable
public class QuickSettings extends TilePageFragment implements
        Preference.OnPreferenceChangeListener {

    private static final String TAG = "QuickSettings";

    private static final String QS_BRIGHTNESS_CATEGORY = "qs_brightness_slider_category";
    private static final String QS_LAYOUT_CATEGORY = "qs_layout_category";

    private static final String KEY_BRIGHTNESS_SLIDER_HAPTIC = "qs_brightness_slider_haptic";
    private static final String KEY_BRIGHTNESS_SLIDER_POSITION = "qs_brightness_slider_position";
    private static final String KEY_MEDIA_SQUIGGLE_ANIMATION = "media_squiggle_animation";
    private static final String KEY_MEDIA_WAVEFORM_SEEKBAR = "media_waveform_seekbar";
    private static final String KEY_QS_PANEL_STYLE_PAGE = "qs_panel_style_page";
    private static final String KEY_REQUIRE_UNLOCKING = "qstile_requires_unlocking";
    private static final String KEY_SHADE_LAYOUT = "shade_layout";
    private static final String KEY_SHOW_DATA_USAGE = "qs_show_data_usage";
    private static final String KEY_SHOW_DATA_USAGE_WINDOW = "qs_show_data_usage_window";
    private static final String KEY_TILE_ANIMATION = "qs_tile_animation_style";
//    private static final String KEY_QS_SHOW_MEDIA_PLAYER = "qs_show_media_player";
//    private static final String KEY_QS_TILE_ALTERNATE_COLOR = "qs_tile_alternate_color";
    private static final String KEY_QS_TILE_HAPTIC = "qs_tile_haptic";
//    private static final String KEY_QS_WIDGET_IOS_MUSIC = "qs_widget_ios_music";
//    private static final String KEY_QS_WIDGET_PANEL = "qs_widget_panel";
//    private static final String KEY_QS_WIDGET_SLIDER_CORNER = "qs_widget_slider_corner";
    private static final String KEY_BRIGHTNESS_SLIDER_SHAPE = "qs_brightness_slider_shape";
    private static final String KEY_SHOW_AUTO_BRIGHTNESS = "qs_show_auto_brightness";
    private static final String KEY_SHOW_VOLUME_SLIDER = "qs_show_volume_slider";
    private static final String KEY_SHOW_RINGER_MODE = "qs_show_ringer_mode";
    private static final String KEY_SHOW_BRIGHTNESS_SLIDER = "qs_show_brightness_slider";
//    private static final String KEY_SINGLE_QS_TONE_ENABLED = "single_qs_tone_enabled";

    private static final int SLIDER_HIDDEN = 0;
    private static final int SLIDER_ALWAYS = 2;
    private static final int SLIDER_MODE_BRIGHTNESS = 0;

    // The tiles that the Remix style has in place of the sliders.
    private static final String REMIX_BRIGHTNESS_TILE = "rrbrightness";
    private static final String REMIX_VOLUME_TILE = "rrvolume";

    private ListPreference mBrightnessSliderPosition;
    private ListPreference mBrightnessSliderShape;
    private Preference mQsPanelStylePage;
    private Preference mShadeLayout;
    private ListPreference mShowBrightnessSlider;
    private SystemSettingListPreference mVolumeSliderMode;
//    private SecureSettingListPreference mQsShowMediaPlayer;
    private SwitchPreferenceCompat mBrightnessSliderHaptic;
//    private SwitchPreferenceCompat mQsTileAlternateColor;
    private SwitchPreferenceCompat mQsTileHaptic;
    private SwitchPreferenceCompat mShowAutoBrightness;
    private SwitchPreferenceCompat mShowRingerMode;
    private MediaSeekBarStylePreference mMediaWaveformSeekBar;
    private Preference mMediaSquiggle;
//    private SystemSettingSwitchPreference mQsWidgetIosMusic;
//    private SystemSettingSwitchPreference mQsWidgetPanel;
//    private SystemSettingSwitchPreference mQsWidgetSliderCorner;
//    private SystemSettingSwitchPreference mSingleQsToneEnabled;

    private final ContentObserver mSliderObserver =
            new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override
                public void onChange(boolean selfChange) {
                    if (isResumed()) updateSliderPreferences();
                }
            };

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.synkaeon_settings_quick_settings);

        final Context context = getContext();

        final PreferenceCategory brightnessCategory = findPreference(QS_BRIGHTNESS_CATEGORY);
        final PreferenceCategory tileCategory = findPreference(QS_LAYOUT_CATEGORY);

        mMediaWaveformSeekBar = findPreference(KEY_MEDIA_WAVEFORM_SEEKBAR);
        if (mMediaWaveformSeekBar != null) {
            mMediaWaveformSeekBar.setOnPreferenceChangeListener(this);
        }
        mMediaSquiggle = findPreference(KEY_MEDIA_SQUIGGLE_ANIMATION);

        mShowBrightnessSlider = findPreference(KEY_SHOW_BRIGHTNESS_SLIDER);
        mShowBrightnessSlider.setOnPreferenceChangeListener(this);

        mVolumeSliderMode = findPreference(KEY_SHOW_VOLUME_SLIDER);
        mVolumeSliderMode.setOnPreferenceChangeListener(this);

        mBrightnessSliderPosition = findPreference(KEY_BRIGHTNESS_SLIDER_POSITION);

        mBrightnessSliderShape = findPreference(KEY_BRIGHTNESS_SLIDER_SHAPE);

        mBrightnessSliderHaptic = findPreference(KEY_BRIGHTNESS_SLIDER_HAPTIC);
        mQsTileHaptic = findPreference(KEY_QS_TILE_HAPTIC);
        boolean hapticAvailable = DeviceUtils.hasVibrator(context);

        if (!hapticAvailable) {
            brightnessCategory.removePreference(mBrightnessSliderHaptic);
            tileCategory.removePreference(mQsTileHaptic);
        }

        mShowAutoBrightness = findPreference(KEY_SHOW_AUTO_BRIGHTNESS);
        boolean automaticAvailable = context.getResources().getBoolean(
                com.android.internal.R.bool.config_automatic_brightness_available);

        if (!automaticAvailable) {
            brightnessCategory.removePreference(mShowAutoBrightness);
        }

        mShowRingerMode = findPreference(KEY_SHOW_RINGER_MODE);

//        mQsShowMediaPlayer = findPreference(KEY_QS_SHOW_MEDIA_PLAYER);
//        mQsShowMediaPlayer.setOnPreferenceChangeListener(this);

//        mQsWidgetPanel = findPreference(KEY_QS_WIDGET_PANEL);
//        mQsWidgetPanel.setOnPreferenceChangeListener(this);
//        mQsWidgetIosMusic = findPreference(KEY_QS_WIDGET_IOS_MUSIC);
//        mQsWidgetSliderCorner = findPreference(KEY_QS_WIDGET_SLIDER_CORNER);
//        updateWidgetPanelDependencies();

//        mSingleQsToneEnabled = findPreference(KEY_SINGLE_QS_TONE_ENABLED);
//        mSingleQsToneEnabled.setOnPreferenceChangeListener(this);

//        mQsTileAlternateColor = findPreference(KEY_QS_TILE_ALTERNATE_COLOR);
//        mQsTileAlternateColor.setOnPreferenceChangeListener(this);

        mQsPanelStylePage = findPreference(KEY_QS_PANEL_STYLE_PAGE);
        mShadeLayout = findPreference(KEY_SHADE_LAYOUT);
    }

    @Override
    public void onResume() {
        super.onResume();
        updatePanelStyleSummary();
        updatePanelStylePreferences();
        updateSliderPreferences();
        updateSquiggle(mMediaWaveformSeekBar.getIntValue(MediaSeekBarStylePreference.STYLE_DEFAULT));
        updateRequireUnlocking();
        final ShadePanelsPreferenceController shadePanels =
                new ShadePanelsPreferenceController(getContext(), KEY_SHADE_LAYOUT);
        mShadeLayout.setVisible(shadePanels.isAvailable());
        mShadeLayout.setSummary(shadePanels.getSummary());
        // SystemUI writes the defaults of a new panel style a moment after the choice.
        final ContentResolver resolver = getContext().getContentResolver();
        for (Uri uri : new Uri[] {
                LineageSettings.Secure.getUriFor(LineageSettings.Secure.QS_SHOW_BRIGHTNESS_SLIDER),
                LineageSettings.Secure.getUriFor(
                        LineageSettings.Secure.QS_BRIGHTNESS_SLIDER_POSITION),
                Settings.System.getUriFor(KEY_SHOW_VOLUME_SLIDER),
                Settings.System.getUriFor(KEY_BRIGHTNESS_SLIDER_SHAPE),
                Settings.System.getUriFor(QsPanelState.KEY_REMIX_TWEAKS),
                Settings.Secure.getUriFor(Settings.Secure.QS_TILES)}) {
            resolver.registerContentObserver(uri, false, mSliderObserver);
        }
    }

    @Override
    public void onPause() {
        getContext().getContentResolver().unregisterContentObserver(mSliderObserver);
        super.onPause();
    }

    /** Shows the slider settings again, which change to the defaults of a panel style with it. */
    private void updateSliderPreferences() {
        final ContentResolver resolver = getContext().getContentResolver();
        final int visibility = LineageSettings.Secure.getIntForUser(resolver,
                LineageSettings.Secure.QS_SHOW_BRIGHTNESS_SLIDER, 1, UserHandle.USER_CURRENT);
        updateSliderVisibilityEntries(visibility);
        mShowBrightnessSlider.setValue(String.valueOf(visibility));
        mBrightnessSliderPosition.setValue(String.valueOf(
                LineageSettings.Secure.getIntForUser(resolver,
                        LineageSettings.Secure.QS_BRIGHTNESS_SLIDER_POSITION, 0,
                        UserHandle.USER_CURRENT)));
        final int mode = Settings.System.getIntForUser(resolver,
                KEY_SHOW_VOLUME_SLIDER, SLIDER_MODE_BRIGHTNESS, UserHandle.USER_CURRENT);
        mVolumeSliderMode.setValue(String.valueOf(mode));
        mBrightnessSliderShape.setValue(String.valueOf(Settings.System.getIntForUser(resolver,
                KEY_BRIGHTNESS_SLIDER_SHAPE, 0, UserHandle.USER_CURRENT)));
        updateSliderDependencies(visibility, mode);
    }

    /**
     * The separate shades have no collapsed panel, so a slider that always shows is one that shows
     * when expanded. The value stays as it is for the combined shade.
     */
    private void updateSliderVisibilityEntries(int visibility) {
        final String[] entries = getResources().getStringArray(
                R.array.quick_settings_show_brightness_slider_entries);
        final String[] values = getResources().getStringArray(
                R.array.quick_settings_show_brightness_slider_values);
        if (QsPanelState.isDualShade(getContext())) {
            mShowBrightnessSlider.setEntries(new String[] {entries[0], entries[1]});
            mShowBrightnessSlider.setEntryValues(new String[] {
                    values[0], visibility == SLIDER_ALWAYS ? values[2] : values[1]});
        } else {
            mShowBrightnessSlider.setEntries(entries);
            mShowBrightnessSlider.setEntryValues(values);
        }
    }

    /**
     * Turns off the slider settings that the panel does not use, and says why. The shape, vibration
     * and automatic brightness are not among them, as the brightness dialog has them too.
     */
    private void updateSliderDependencies(int visibility, int mode) {
        final Context context = getContext();
        int visibilityReason = 0;
        int positionReason =
                visibility == SLIDER_HIDDEN ? R.string.quick_settings_slider_unavailable : 0;
        int modeReason = positionReason;
        int ringerReason = 0;
        // The modular styles have a ringer control of their own instead of a button at the slider.
        if (LayoutSettings.usesAospGrid(context)) {
            final JSONObject tweaks = QsPanelState.getRemixTweaks(context);
            if (tweaks != null) {
                final boolean dualShade = QsPanelState.isDualShade(context);
                final boolean inGrid = QsPanelState.hasTile(context, REMIX_BRIGHTNESS_TILE);
                final String place = tweaks.optString("sliderPlace");
                if (inGrid || !place.isEmpty()) {
                    // The collapsed panel only knows the tile, not the place from the editor.
                    final boolean collapsed =
                            !inGrid && !dualShade && visibility == SLIDER_ALWAYS;
                    final boolean expanded = !inGrid && !"OFF".equals(place);
                    final boolean byMedia = tweaks.optBoolean("slidersByMedia",
                            tweaks.optInt("shapeFrom", QsPanelState.getRemixLook(
                                    context.getContentResolver()))
                                    == QsStylePreviewView.LOOK_CIRCLES);
                    visibilityReason = !dualShade && (!inGrid || byMedia)
                            ? 0 : R.string.quick_settings_set_in_editor;
                    positionReason = collapsed ? 0 : R.string.quick_settings_set_in_editor;
                    modeReason = collapsed || expanded
                            ? 0 : R.string.quick_settings_set_in_editor;
                }
                if (modeReason == 0 && dualShade
                        && QsPanelState.hasTile(context, REMIX_VOLUME_TILE)) {
                    modeReason = R.string.quick_settings_set_in_editor;
                }
            }
            ringerReason = modeReason != 0 || mode != SLIDER_MODE_BRIGHTNESS
                    ? modeReason : R.string.qs_show_ringer_mode_unavailable;
        }
        setUnavailable(mShowBrightnessSlider, visibilityReason);
        setUnavailable(mBrightnessSliderPosition, positionReason);
        setUnavailable(mVolumeSliderMode, modeReason);
        mShowRingerMode.setEnabled(ringerReason == 0);
        mShowRingerMode.setSummary(
                ringerReason == 0 ? R.string.qs_show_ringer_mode_summary : ringerReason);
    }

    /** Disables [pref] and gives [reason] as its summary, or shows its value again without one. */
    private static void setUnavailable(ListPreference pref, int reason) {
        pref.setEnabled(reason == 0);
        if (reason != 0) {
            pref.setSummary(reason);
        } else {
            // An empty summary makes the preference follow its value again
            pref.setSummary("");
            pref.setValue(pref.getValue());
        }
    }

    /** Hides what the tiles and the actions of the panel style do not have. */
    private void updatePanelStylePreferences() {
        findPreference(KEY_TILE_ANIMATION).setVisible(hasTileAnimation(getContext()));
        final boolean hasFooter = LayoutSettings.usesAospGrid(getContext());
        findPreference(KEY_SHOW_DATA_USAGE).setVisible(hasFooter);
        findPreference(KEY_SHOW_DATA_USAGE_WINDOW).setVisible(hasFooter);
    }

    private static boolean hasTileAnimation(Context context) {
        return QsPanelStyleSettings.getPanelStyle(context.getContentResolver())
                == QsPanelStyleSettings.PANEL_STYLE_AOSP;
    }

    private void updateSquiggle(int seekBarStyle) {
        final boolean available = seekBarStyle == MediaSeekBarStylePreference.STYLE_DEFAULT;
        mMediaSquiggle.setEnabled(available);
        mMediaSquiggle.setSummary(available ? R.string.media_squiggle_animation_summary
                : R.string.media_squiggle_animation_unavailable);
    }

    private void updateRequireUnlocking() {
        final boolean secure =
                getContext().getSystemService(KeyguardManager.class).isDeviceSecure();
        final Preference pref = findPreference(KEY_REQUIRE_UNLOCKING);
        pref.setEnabled(secure);
        pref.setSummary(secure ? R.string.quick_settings_require_unlock_summary
                : R.string.quick_settings_require_unlock_unavailable);
    }

    /** Shows the panel style that is picked on its own page. */
    private void updatePanelStyleSummary() {
        if (mQsPanelStylePage == null) {
            return;
        }
        final int style = Settings.System.getIntForUser(getContext().getContentResolver(),
                Settings.System.QS_PANEL_STYLE, 0, UserHandle.USER_CURRENT);
        final String[] values = getResources().getStringArray(R.array.qs_panel_style_values);
        final String[] entries = getResources().getStringArray(R.array.qs_panel_style_entries);
        for (int i = 0; i < values.length && i < entries.length; i++) {
            if (values[i].equals(String.valueOf(style))) {
                mQsPanelStylePage.setSummary(entries[i]);
                return;
            }
        }
    }

//    private void updateWidgetPanelDependencies() {
//        boolean enabled = Settings.System.getInt(
//                getContext().getContentResolver(), KEY_QS_WIDGET_PANEL, 0) == 1;

//        mQsWidgetIosMusic.setVisible(enabled);
//        mQsWidgetSliderCorner.setVisible(enabled);
//        mQsShowMediaPlayer.setVisible(!enabled);
//    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (preference == mShowBrightnessSlider) {
            int value = Integer.parseInt((String) newValue);
            updateSliderDependencies(value,
                    mVolumeSliderMode.getIntValue(SLIDER_MODE_BRIGHTNESS));
            return true;
        } else if (preference == mVolumeSliderMode) {
            updateSliderDependencies(Integer.parseInt(mShowBrightnessSlider.getValue()),
                    Integer.parseInt((String) newValue));
            return true;
        } else if (preference == mBrightnessSliderHaptic
                || preference == mMediaWaveformSeekBar) {
            if (preference == mMediaWaveformSeekBar) {
                updateSquiggle(Integer.parseInt((String) newValue));
            }
            SystemUtils.showSystemUiRestartDialog(getActivity());
            return true;
        }
        return false;
    }

    @Override
    public int getMetricsCategory() {
        return MetricsEvent.AEONLAB;
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.synkaeon_settings_quick_settings) {

                @Override
                public List<String> getNonIndexableKeys(Context context) {
                    List<String> keys = super.getNonIndexableKeys(context);
                    final Resources res = context.getResources();

                    boolean automaticAvailable = res.getBoolean(
                            com.android.internal.R.bool.config_automatic_brightness_available);
                    if (!automaticAvailable) {
                        keys.add(KEY_SHOW_AUTO_BRIGHTNESS);
                    }

                    boolean hapticAvailable = DeviceUtils.hasVibrator(context);
                    if (!hapticAvailable) {
                        keys.add(KEY_BRIGHTNESS_SLIDER_HAPTIC);
                        keys.add(KEY_QS_TILE_HAPTIC);
                    }

                    if (!ShadePanelsPreferenceController.isDualShadeAvailable(context)) {
                        keys.add(KEY_SHADE_LAYOUT);
                    }

                    if (!hasTileAnimation(context)) {
                        keys.add(KEY_TILE_ANIMATION);
                    }

                    if (!LayoutSettings.usesAospGrid(context)) {
                        keys.add(KEY_SHOW_DATA_USAGE);
                        keys.add(KEY_SHOW_DATA_USAGE_WINDOW);
                    }

//                    if (Settings.System.getInt(resolver, KEY_QS_WIDGET_PANEL, 0) == 1) {
//                        keys.add(KEY_QS_SHOW_MEDIA_PLAYER);
//                    } else {
//                        keys.add(KEY_QS_WIDGET_IOS_MUSIC);
//                        keys.add(KEY_QS_WIDGET_SLIDER_CORNER);
//                    }

                    return keys;
                }
            };
}
