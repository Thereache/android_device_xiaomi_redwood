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
import android.view.Display;

/**
 * DC dimming from the Suvkernel display driver. The app only sets a property;
 * init.redwood.dc_dimming.rc writes it to the kernel, also at every boot.
 */
public final class DcDimmingUtils {
    static final String PREF_DC_DIMMING = "dc_dimming";
    static final String PROP_DC_DIMMING = "persist.sys.dc_dimming";

    // Time for init to write the property to the kernel before the brightness nudge
    private static final long APPLY_DELAY_MS = 300;
    // Smallest brightness step that still makes the panel get a new level
    private static final float NUDGE = 0.002f;

    private DcDimmingUtils() {}

    static boolean isEnabled() {
        return SystemProperties.getBoolean(PROP_DC_DIMMING, false);
    }

    static void setEnabled(Context context, boolean enabled) {
        SystemProperties.set(PROP_DC_DIMMING, enabled ? "1" : "0");
        // The kernel applies the change on the next backlight write; make one
        // now so the switch works without touching the brightness slider.
        new Handler(Looper.getMainLooper()).postDelayed(() -> nudgeBrightness(context),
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
