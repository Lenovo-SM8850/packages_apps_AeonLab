/*
 * SPDX-FileCopyrightText: 2016 The CyanogenMod project
 * SPDX-FileCopyrightText: 2017-2023 The LineageOS project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.synkaeon.settings.utils;

import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.display.AmbientDisplayConfiguration;
import android.hardware.fingerprint.FingerprintManager;
import android.hardware.fingerprint.FingerprintSensorPropertiesInternal;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Vibrator;
import android.view.Display;
import android.view.DisplayCutout;
import android.view.Surface;

public class DeviceUtils {

    /* returns whether the device has a centered display cutout or not. */
    public static boolean hasCenteredCutout(Context context) {
        Display display = context.getDisplay();
        DisplayCutout cutout = display.getCutout();
        if (cutout != null) {
            Point realSize = new Point();
            display.getRealSize(realSize);

            switch (display.getRotation()) {
                case Surface.ROTATION_0: {
                    Rect rect = cutout.getBoundingRectTop();
                    return !(rect.left <= 0 || rect.right >= realSize.x);
                }
                case Surface.ROTATION_90: {
                    Rect rect = cutout.getBoundingRectLeft();
                    return !(rect.top <= 0 || rect.bottom >= realSize.y);
                }
                case Surface.ROTATION_180: {
                    Rect rect = cutout.getBoundingRectBottom();
                    return !(rect.left <= 0 || rect.right >= realSize.x);
                }
                case Surface.ROTATION_270: {
                    Rect rect = cutout.getBoundingRectRight();
                    return !(rect.top <= 0 || rect.bottom >= realSize.y);
                }
            }
        }
        return false;
    }

    public static boolean hasDisplayCutout(Context context) {
        // Display.getCutout() depends on the rotation and can hide the cutout in landscape.
        return !context.getString(
                com.android.internal.R.string.config_mainBuiltInDisplayCutout).isEmpty();
    }

    public static boolean deviceSupportsBluetooth(Context ctx) {
        BluetoothManager bluetoothManager = (BluetoothManager)
                ctx.getSystemService(Context.BLUETOOTH_SERVICE);
        return (bluetoothManager.getAdapter() != null);
    }

    public static boolean hasVibrator(Context context) {
        Vibrator vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        if (vibrator == null || !vibrator.hasVibrator()) {
            return false;
        }
        return true;
    }

    public static boolean isAlwaysOnAvailable(Context context) {
        return new AmbientDisplayConfiguration(context).alwaysOnAvailable();
    }

    public static boolean hasFace(Context context) {
        return context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_FACE);
    }

    public static boolean hasFingerprint(Context context) {
        FingerprintManager fp = (FingerprintManager) context.getSystemService(Context.FINGERPRINT_SERVICE);
        if (fp == null || !fp.isHardwareDetected()) {
            return false;
        }
        return true;
    }

    /* returns whether the device has an under-display fingerprint sensor. */
    public static boolean hasUdfps(Context context) {
        FingerprintManager fp = context.getSystemService(FingerprintManager.class);
        if (fp == null) {
            return false;
        }
        for (FingerprintSensorPropertiesInternal props : fp.getSensorPropertiesInternal()) {
            if (props.isAnyUdfpsType()) {
                return true;
            }
        }
        return false;
    }
}
