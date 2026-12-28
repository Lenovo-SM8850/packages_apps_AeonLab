/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.fragments.quicksettings;

import android.content.ContentResolver;
import android.content.Context;
import android.os.UserHandle;
import android.provider.Settings;
import android.text.TextUtils;

import com.android.settings.system.ShadePanelsPreferenceController;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;

/** What the shade is set to outside of a page whose options depend on it. */
public final class QsPanelState {

    static final String KEY_REMIX_TWEAKS = "qs_remix_tweaks";

    private QsPanelState() {}

    public static boolean isDualShade(Context context) {
        return ShadePanelsPreferenceController.isDualShadeAvailable(context)
                && Settings.Secure.getIntForUser(context.getContentResolver(),
                Settings.Secure.DUAL_SHADE, 1, UserHandle.USER_CURRENT) != 0;
    }

    /**
     * The changes the Quick Settings editor made to the Remix look in use, null with another panel
     * style. SystemUI keeps them by look, and takes a store it cannot read for an empty one.
     */
    static JSONObject getRemixTweaks(Context context) {
        final ContentResolver resolver = context.getContentResolver();
        if (QsPanelStyleSettings.getPanelStyle(resolver)
                != QsPanelStyleSettings.PANEL_STYLE_REMIX) {
            return null;
        }
        final String store = Settings.System.getStringForUser(resolver, KEY_REMIX_TWEAKS,
                UserHandle.USER_CURRENT);
        JSONObject tweaks = null;
        if (!TextUtils.isEmpty(store)) {
            try {
                tweaks = new JSONObject(store).optJSONObject(String.valueOf(getRemixLook(resolver)));
            } catch (JSONException e) {
                // Empty, as in SystemUI.
            }
        }
        return tweaks != null ? tweaks : new JSONObject();
    }

    static int getRemixLook(ContentResolver resolver) {
        return Settings.System.getIntForUser(resolver, QsPanelStyleSettings.KEY_QS_REMIX_STYLE,
                QsStylePreviewView.LOOK_STOCK, UserHandle.USER_CURRENT);
    }

    static boolean hasTile(Context context, String spec) {
        final String tiles = Settings.Secure.getStringForUser(context.getContentResolver(),
                Settings.Secure.QS_TILES, UserHandle.USER_CURRENT);
        return tiles != null && Arrays.asList(tiles.split(",")).contains(spec);
    }
}
