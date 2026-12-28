/*
 * Copyright (C) 2023-2024 the risingOS Android Project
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
package org.synkaeon.settings.fragments.themes;

import android.app.WallpaperManager;
import android.os.Bundle;
import android.os.SystemProperties;

import androidx.preference.Preference;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;

import org.synkaeon.settings.utils.SystemUtils;

@SearchIndexable
public class Wallpaper extends SettingsPreferenceFragment 
            implements Preference.OnPreferenceChangeListener {
    public static final String TAG = "Wallpaper";
    
    private Preference mBlurWpPref;
    private Preference mBlurWpStylePref;
    private Preference mEffectTypePref;
    private Preference mEffectTargetPref;
    private Preference mSaturationPref;
    private Preference mPixelationPref;
    private Preference mVignettePref;
    private Preference mPosterizePref;
    private Preference mDimPref;
    private Preference mDimLvlPref;
    
    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.wallpaper_settings);
        
        mBlurWpPref = findPreference("persist.sys.wallpaper.blur_enabled");
        mBlurWpPref.setOnPreferenceChangeListener(this);
        
        mBlurWpStylePref = findPreference("persist.sys.wallpaper.blur_type");
        mBlurWpStylePref.setOnPreferenceChangeListener(this);
        
        mEffectTypePref = findPreference("persist.sys.wallpaper.effect_type");
        mEffectTypePref.setOnPreferenceChangeListener(this);
        
        mEffectTargetPref = findPreference("persist.sys.wallpaper.effect_target");
        mEffectTargetPref.setOnPreferenceChangeListener(this);
        
        mSaturationPref = findPreference("persist.sys.wallpaper.saturation_level");
        mSaturationPref.setOnPreferenceChangeListener(this);
        
        mPixelationPref = findPreference("persist.sys.wallpaper.pixelation_size");
        mPixelationPref.setOnPreferenceChangeListener(this);
        
        mVignettePref = findPreference("persist.sys.wallpaper.vignette_intensity");
        mVignettePref.setOnPreferenceChangeListener(this);
        
        mPosterizePref = findPreference("persist.sys.wallpaper.posterize_levels");
        mPosterizePref.setOnPreferenceChangeListener(this);
        
        mDimPref = findPreference("persist.sys.wallpaper.dim_enabled");
        mDimPref.setOnPreferenceChangeListener(this);
        
        mDimLvlPref = findPreference("persist.sys.wallpaper.dim_level");
        mDimLvlPref.setOnPreferenceChangeListener(this);
    }

    @Override
    public void onResume() {
        super.onResume();
        updateLiveWallpaperState();
        updateEffectDependencies(
                SystemProperties.getInt("persist.sys.wallpaper.effect_type", 0),
                SystemProperties.getInt("persist.sys.wallpaper.effect_target", 0));
        updateBlurDependencies(
                SystemProperties.getInt("persist.sys.wallpaper.blur_enabled", 0));
        updateDimDependencies(
                SystemProperties.getInt("persist.sys.wallpaper.dim_enabled", 0));
    }
    
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (preference == mBlurWpPref 
                || preference == mBlurWpStylePref 
                || preference == mEffectTypePref
                || preference == mEffectTargetPref
                || preference == mSaturationPref
                || preference == mPixelationPref
                || preference == mVignettePref
                || preference == mPosterizePref
                || preference == mDimPref 
                || preference == mDimLvlPref) {
            
            if (preference == mEffectTypePref) {
                updateEffectDependencies(Integer.parseInt((String) newValue),
                        SystemProperties.getInt("persist.sys.wallpaper.effect_target", 0));
            } else if (preference == mEffectTargetPref) {
                updateEffectDependencies(
                        SystemProperties.getInt("persist.sys.wallpaper.effect_type", 0),
                        Integer.parseInt((String) newValue));
            } else if (preference == mBlurWpPref) {
                updateBlurDependencies(Integer.parseInt((String) newValue));
            } else if (preference == mDimPref) {
                updateDimDependencies(Integer.parseInt((String) newValue));
            }
            
            SystemUtils.showSystemUiRestartDialog(getContext());
            return true;
        }
        return false;
    }
    
    /** The effects are drawn by the static wallpaper only. */
    private void updateLiveWallpaperState() {
        final WallpaperManager wm = WallpaperManager.getInstance(getContext());
        final boolean isLive = wm.getWallpaperInfo(WallpaperManager.FLAG_SYSTEM) != null
                && (wm.getWallpaperId(WallpaperManager.FLAG_LOCK) < 0
                        || wm.getWallpaperInfo(WallpaperManager.FLAG_LOCK) != null);
        for (Preference pref : new Preference[] {mBlurWpPref, mEffectTypePref, mDimPref}) {
            pref.getParent().setEnabled(!isLive);
            pref.setSummary(isLive ? getString(R.string.wallpaper_effects_live_info) : "%s");
        }
    }

    private void updateEffectDependencies(int effectType, int effectTarget) {
        final boolean isApplied = effectTarget > 0;
        mEffectTargetPref.setVisible(effectType > 0);
        mVignettePref.setVisible(isApplied && effectType == 3);
        mPixelationPref.setVisible(isApplied && effectType == 4);
        mSaturationPref.setVisible(isApplied && effectType == 5);
        mPosterizePref.setVisible(isApplied && effectType == 11);
    }
    
    private void updateBlurDependencies(int blurEnabled) {
        mBlurWpStylePref.setVisible(blurEnabled > 0);
    }
    
    private void updateDimDependencies(int dimEnabled) {
        mDimLvlPref.setVisible(dimEnabled > 0);
    }
    
    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.AEONLAB;
    }
    
    /**
     * For search
     */
    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.wallpaper_settings);
}
