/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.fragments.themes;

import android.content.ContentResolver;
import android.content.Context;
import android.os.Bundle;
import android.os.SystemProperties;
import android.os.UserHandle;
import android.provider.Settings;

import androidx.preference.Preference;
import androidx.preference.Preference.OnPreferenceChangeListener;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceScreen;

import com.android.internal.logging.nano.MetricsProto.MetricsEvent;
import com.android.internal.util.synkaeon.ThemeUtils;
import com.android.internal.util.synkaeon.Utils;
import com.android.settings.R;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;

import java.util.List;

import org.synkaeon.settings.fragments.TilePageFragment;
import org.synkaeon.settings.fragments.themes.fonts.EmojiController;
import org.synkaeon.settings.fragments.themes.fonts.FontController;
import org.synkaeon.settings.preferences.SystemPropertySwitchPreference;
import org.synkaeon.settings.utils.DeviceUtils;
import org.synkaeon.settings.utils.PreferenceUtils;
import org.synkaeon.settings.utils.RelatedLinks;

@SearchIndexable
public class Themes extends TilePageFragment {

    private static final String TAG = "Themes";

    private static final String KEY_ANIMATIONS_CATEGORY = "themes_visual_effects_category";
    private static final String KEY_BOOT_ANIMATION = "boot_animation";
    private static final String KEY_EMOJI = "persist.sys.ax_emoji_style";
    private static final String KEY_FONT = "system_font";
    private static final String KEY_ICONS_CATEGORY = "themes_icons_category";
    private static final String KEY_NAVBAR_ICONS = "android.theme.customization.navbar";
    private static final String KEY_UDFPS_ANIMATION = "udfps_animation";
    private static final String KEY_UDFPS_ICON = "udfps_icon";
    private static final String KEY_VOLUME_PANEL_STYLE = "volume_panel_style_settings";

    private Preference mNavbarIcons;
    private Preference mUdfpsAnimation;
    private Preference mUdfpsIcon;
    private PreferenceCategory mAnimationsCategory;
    private PreferenceCategory mIconsCategory;
    private SystemPropertySwitchPreference mSearchBar;
    private ThemeUtils mThemeUtils;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.synkaeon_settings_themes);
        RelatedLinks.update(this);
        mThemeUtils = ThemeUtils.getInstance(getContext());

        final Context context = getContext();
        final PreferenceScreen prefScreen = getPreferenceScreen();

        mIconsCategory = findPreference(KEY_ICONS_CATEGORY);
        mNavbarIcons = findPreference(KEY_NAVBAR_ICONS);
        mUdfpsIcon = findPreference(KEY_UDFPS_ICON);
        mAnimationsCategory = findPreference(KEY_ANIMATIONS_CATEGORY);
        mUdfpsAnimation = findPreference(KEY_UDFPS_ANIMATION);

        if (!DeviceUtils.hasUdfps(context)) {
            mIconsCategory.removePreference(mUdfpsIcon);
            mAnimationsCategory.removePreference(mUdfpsAnimation);
        } else {
            if (!Utils.isPackageInstalled(context, "org.synkaeon.udfps.icons")) {
                mIconsCategory.removePreference(mUdfpsIcon);
            }
            if (!Utils.isPackageInstalled(context, "org.synkaeon.udfps.animations")) {
                mAnimationsCategory.removePreference(mUdfpsAnimation);
            }
        }

        updateIconRows();
        updateBootAnimationSummary();
        updateFontSummary();
        updateEmojiSummary();
        updateVolumePanelStyleSummary();
        updateNavbarIconsSummary();
    }

    private void updateIconRows() {
        mNavbarIcons.setVisible(!isGestureNavigationEnabled(getContext()));
        // Do not leave a title without rows.
        mIconsCategory.setVisible(mNavbarIcons.isVisible()
                || mIconsCategory.findPreference(KEY_UDFPS_ICON) != null);
    }

    private void updateBootAnimationSummary() {
        Preference pref = findPreference(KEY_BOOT_ANIMATION);
        if (pref == null) return;
        pref.setSummary(new BootAnimationController(getContext(), KEY_BOOT_ANIMATION).getSummary());
    }

    private void updateFontSummary() {
        Preference pref = findPreference(KEY_FONT);
        if (pref == null) return;
        pref.setSummary(new FontController(getContext()).getSummary());
    }

    private void updateEmojiSummary() {
        Preference pref = findPreference(KEY_EMOJI);
        if (pref == null) return;
        new EmojiController(getContext()).bindSummary(pref);
    }

    private void updateVolumePanelStyleSummary() {
        Preference pref = findPreference(KEY_VOLUME_PANEL_STYLE);
        if (pref == null) return;
        pref.setSummary(VolumePanelStyleSettings.currentStyleLabel(getContext()));
    }

    private void updateNavbarIconsSummary() {
        if (mNavbarIcons == null) return;
        mNavbarIcons.setSummary(NavigationBarIcons.currentSummary(getContext()));
    }

    @Override
    public void onResume() {
        super.onResume();
        updateIconRows();
        updateBootAnimationSummary();
        updateFontSummary();
        updateEmojiSummary();
        updateVolumePanelStyleSummary();
        updateNavbarIconsSummary();
        PreferenceUtils.reloadCustomPrimarySwitches(getPreferenceScreen());
    }

    @Override
    public int getMetricsCategory() {
        return MetricsEvent.AEONLAB;
    }

    private static boolean isGestureNavigationEnabled(Context context) {
        return Settings.Secure.getIntForUser(context.getContentResolver(),
                Settings.Secure.NAVIGATION_MODE, 0, UserHandle.USER_CURRENT) == 2;
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.synkaeon_settings_themes) {

                @Override
                public List<String> getNonIndexableKeys(Context context) {
                    List<String> keys = super.getNonIndexableKeys(context);

                    if (!DeviceUtils.hasUdfps(context)) {
                        keys.add(KEY_UDFPS_ICON);
                        keys.add(KEY_UDFPS_ANIMATION);
                    } else {
                        if (!Utils.isPackageInstalled(context, "org.synkaeon.udfps.icons")) {
                            keys.add(KEY_UDFPS_ICON);
                        }
                        if (!Utils.isPackageInstalled(context, "org.synkaeon.udfps.animations")) {
                            keys.add(KEY_UDFPS_ANIMATION);
                        }
                    }

                    if (isGestureNavigationEnabled(context)) {
                        keys.add(KEY_NAVBAR_ICONS);
                    }

                    return keys;
                }
            };
}
