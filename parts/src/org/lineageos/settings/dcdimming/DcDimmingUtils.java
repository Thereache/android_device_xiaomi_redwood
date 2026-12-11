/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.dcdimming;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemProperties;
import android.util.Log;
import android.view.Display;

/**
 * DC dimming from the Suvkernel display driver. The app only sets properties;
 * init.redwood.dc_dimming.rc writes them to the kernel, also at every boot.
 */
public final class DcDimmingUtils {
    private static final String TAG = "DcDimmingUtils";
    static final String PREF_DC_DIMMING = "dc_dimming";
    static final String PREF_THRESHOLD = "dc_dimming_threshold";
    static final String PROP_DC_DIMMING = "persist.sys.dc_dimming";
    static final String PROP_THRESHOLD = "persist.sys.dc_dimming_threshold";

    // Panel backlight level at 100% normal (non-HBM) brightness; the kernel's
    // threshold is a raw level on this scale
    private static final int BACKLIGHT_MAX = 2047;
    private static final int PERCENT = 100;

    // Time for init to write the property to the kernel before the brightness nudge
    private static final long APPLY_DELAY_MS = 300;
    // Smallest brightness step that still makes the panel get a new level
    private static final float NUDGE = 0.002f;

    private DcDimmingUtils() {}

    static boolean isEnabled() {
        return SystemProperties.getBoolean(PROP_DC_DIMMING, false);
    }

    /** Returns false if the property could not be set (e.g. denied by SELinux). */
    static boolean setEnabled(Context context, boolean enabled) {
        return setProp(context, PROP_DC_DIMMING, enabled ? "1" : "0");
    }

    /** Threshold in percent of normal maximum brightness. */
    static int getThresholdPercent(int defaultPercent) {
        int level = SystemProperties.getInt(PROP_THRESHOLD, -1);
        if (level < 0) {
            return defaultPercent;
        }
        return Math.round(level * (float) PERCENT / BACKLIGHT_MAX);
    }

    /** Returns false if the property could not be set (e.g. denied by SELinux). */
    static boolean setThresholdPercent(Context context, int percent) {
        int level = Math.round(percent * (float) BACKLIGHT_MAX / PERCENT);
        return setProp(context, PROP_THRESHOLD, Integer.toString(level));
    }

    private static boolean setProp(Context context, String key, String value) {
        try {
            SystemProperties.set(key, value);
        } catch (RuntimeException e) {
            Log.e(TAG, "Failed to set " + key, e);
            return false;
        }
        applySoon(context);
        return true;
    }

    // The kernel applies a change on the next backlight write; make one now so
    // the change shows without touching the brightness slider.
    private static void applySoon(Context context) {
        Context app = context.getApplicationContext();
        new Handler(Looper.getMainLooper()).postDelayed(() -> nudgeBrightness(app),
                APPLY_DELAY_MS);
    }

    private static void nudgeBrightness(Context context) {
        DisplayManager dm = context.getSystemService(DisplayManager.class);
        float level = dm.getBrightness(Display.DEFAULT_DISPLAY);
        float nudged = level > NUDGE ? level - NUDGE : level + NUDGE;
        dm.setBrightness(Display.DEFAULT_DISPLAY, nudged);
        dm.setBrightness(Display.DEFAULT_DISPLAY, level);
    }
}
