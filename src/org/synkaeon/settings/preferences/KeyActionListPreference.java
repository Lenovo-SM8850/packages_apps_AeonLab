/*
 * SPDX-FileCopyrightText: Evolution X
 * SPDX-License-Identifier: Apache-2.0
 */

package org.synkaeon.settings.preferences;

import android.app.settings.SettingsEnums;
import android.content.Context;
import android.util.AttributeSet;

import org.synkaeon.settings.fragments.miscellaneous.LaunchAppAction;
import org.lineageos.internal.util.DeviceKeysConstants.Action;
import org.lineageos.internal.util.KeyActions;

import java.util.ArrayList;
import java.util.List;

/**
 * Picks the action of a gesture. The key is the setting of the gesture, and the entries are the
 * actions this device can perform.
 */
public class KeyActionListPreference extends PickerListPreference {
    private final List<Action> mAvailableActions;
    private Action mDefaultAction = Action.NOTHING;
    private CharSequence mActionSummary;

    public KeyActionListPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        mAvailableActions = KeyActions.getAvailable(context);
        // The action is stored in callChangeListener.
        setPersistent(false);
        setSummaryProvider(preference -> mActionSummary);
    }

    @Override
    protected void onSetInitialValue(Object defaultValue) {
        mDefaultAction = Action.fromIntSafe(Integer.parseInt((String) defaultValue));
        refresh();
    }

    /** Shows the stored action, which the app picker changes too. */
    public void refresh() {
        final Action action =
                LaunchAppAction.getAction(getContext(), getKey(), mDefaultAction);
        setValue(Integer.toString(action.getValue()));
    }

    @Override
    public void setValue(String value) {
        final Action action = Action.fromIntSafe(Integer.parseInt(value));
        updateEntries(action);
        mActionSummary = LaunchAppAction.getActionSummary(getContext(), getKey(), action);
        super.setValue(value);
        notifyChanged();
    }

    /** Lists the available actions, and the current one even if it is not available. */
    private void updateEntries(Action current) {
        final List<Action> actions = new ArrayList<>(mAvailableActions);
        if (!actions.contains(current)) {
            actions.add(current);
        }
        setEntries(actions.stream().map(action -> KeyActions.getLabel(getContext(), action))
                .toArray(CharSequence[]::new));
        setEntryValues(actions.stream().map(action -> Integer.toString(action.getValue()))
                .toArray(CharSequence[]::new));
    }

    @Override
    public boolean callChangeListener(Object newValue) {
        final Action action = Action.fromIntSafe(Integer.parseInt((String) newValue));
        if (action == Action.LAUNCH_APP) {
            // The app picker sets the action once an app is picked.
            LaunchAppAction.openPicker(getContext(), getKey(), getTitle(),
                    SettingsEnums.SETTINGS_GESTURES);
            return false;
        }
        if (!super.callChangeListener(newValue)) {
            return false;
        }
        LaunchAppAction.setAction(getContext(), getKey(), action);
        return true;
    }
}
