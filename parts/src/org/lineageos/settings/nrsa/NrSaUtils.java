/*
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.nrsa;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.HwBinder;
import android.os.HwParcel;
import android.os.IHwBinder;
import android.util.Log;

import androidx.preference.PreferenceManager;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

/**
 * Turns 5G standalone (SA) on or off for one SIM slot.
 *
 * The modem keeps an NR5G disable mode per subscription, which the carrier
 * configuration (MBN) sets: Airtel's turns SA off, Jio's leaves it on. Qualcomm's
 * RIL takes a raw OEM hook request, QCRIL_EVT_HOOK_SA_NSA_SWITCH_STATE_REQ, that
 * sets it: 0 leaves both SA and NSA on, 1 turns SA off. The modem keeps the value
 * until the carrier configuration is applied again, for example after a SIM change,
 * so the choice is applied again at every boot.
 */
public final class NrSaUtils {

    private static final String TAG = "NrSaUtils";

    static final String PREF_PREFIX = "nr_sa_slot_";

    private static final String IFACE = "vendor.qti.hardware.radio.qcrilhook@1.0::IQtiOemHook";
    private static final int TRANSACTION_OEM_HOOK_RAW_REQUEST = 2;
    private static final int HOOK_SA_NSA_SWITCH_STATE_REQ = 0x8029e;
    private static final int MODE_SA_AND_NSA = 0;
    private static final int MODE_SA_OFF = 1;

    private NrSaUtils() {}

    static String prefKey(int slot) {
        return PREF_PREFIX + slot;
    }

    /** Applies the saved choice of every slot. Slots the user never touched are left alone. */
    public static void restore(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        new Thread(() -> {
            for (int slot = 0; slot < 2; slot++) {
                String key = prefKey(slot);
                if (prefs.contains(key)) {
                    setEnabled(slot, prefs.getBoolean(key, false));
                }
            }
        }, TAG).start();
    }

    /** Sends the request to the RIL instance of the slot. Returns false if it could not be sent. */
    static boolean setEnabled(int slot, boolean enabled) {
        byte[] magic = "QOEMHOOK".getBytes(StandardCharsets.US_ASCII);
        int mode = enabled ? MODE_SA_AND_NSA : MODE_SA_OFF;
        ArrayList<Byte> msg = new ArrayList<>(magic.length + 12);
        for (byte b : magic) {
            msg.add(b);
        }
        addInt(msg, HOOK_SA_NSA_SWITCH_STATE_REQ);
        addInt(msg, 4);
        addInt(msg, mode);

        HwParcel request = new HwParcel();
        try {
            IHwBinder hook = HwBinder.getService(IFACE, "oemhook" + slot);
            request.writeInterfaceToken(IFACE);
            request.writeInt32(0);
            request.writeInt8Vector(msg);
            hook.transact(TRANSACTION_OEM_HOOK_RAW_REQUEST, request, new HwParcel(),
                    IHwBinder.FLAG_ONEWAY);
            Log.i(TAG, "Slot " + slot + ": 5G SA " + (enabled ? "on" : "off"));
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Slot " + slot + ": failed to send the SA/NSA request", e);
            return false;
        } finally {
            request.releaseTemporaryStorage();
        }
    }

    private static void addInt(ArrayList<Byte> list, int value) {
        for (int i = 0; i < 4; i++) {
            list.add((byte) (value >> (8 * i)));
        }
    }
}
