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
 * sets it: 0 leaves both SA and NSA on, 1 turns SA off.
 *
 * On SA the modem also refuses to place IMS calls over NR unless its NR5G full voice
 * switch is on (the dial fails with QMI_ERR_INCOMPATIBLE_STATE), and Airtel's MBN
 * leaves it off. QCRIL_EVT_HOOK_SET_NR5G_FULL_VOICE_SUPPORT_REQ sets it, so it is
 * turned on together with SA. The modem keeps both values until the carrier
 * configuration is applied again, for example after a SIM change, so the choice is
 * applied again at every boot.
 */
public final class NrSaUtils {

    private static final String TAG = "NrSaUtils";

    static final String PREF_PREFIX = "nr_sa_slot_";

    private static final String IFACE = "vendor.qti.hardware.radio.qcrilhook@1.0::IQtiOemHook";
    private static final int TRANSACTION_OEM_HOOK_RAW_REQUEST = 2;
    private static final int HOOK_SA_NSA_SWITCH_STATE_REQ = 0x8029e;
    private static final int HOOK_SET_NR5G_FULL_VOICE_REQ = 0x802ac;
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

    /** Sends the requests to the RIL instance of the slot. Returns false if they could not be sent. */
    static boolean setEnabled(int slot, boolean enabled) {
        try {
            IHwBinder hook = HwBinder.getService(IFACE, "oemhook" + slot);
            sendHook(hook, HOOK_SA_NSA_SWITCH_STATE_REQ,
                    new int[] { enabled ? MODE_SA_AND_NSA : MODE_SA_OFF });
            // The RIL reads the state from the second word when there are two.
            sendHook(hook, HOOK_SET_NR5G_FULL_VOICE_REQ, new int[] { 0, enabled ? 1 : 0 });
            Log.i(TAG, "Slot " + slot + ": 5G SA and NR voice " + (enabled ? "on" : "off"));
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Slot " + slot + ": failed to send the SA requests", e);
            return false;
        }
    }

    private static void sendHook(IHwBinder hook, int id, int[] payload) throws Exception {
        byte[] magic = "QOEMHOOK".getBytes(StandardCharsets.US_ASCII);
        ArrayList<Byte> msg = new ArrayList<>(magic.length + 8 + 4 * payload.length);
        for (byte b : magic) {
            msg.add(b);
        }
        addInt(msg, id);
        addInt(msg, 4 * payload.length);
        for (int value : payload) {
            addInt(msg, value);
        }

        HwParcel request = new HwParcel();
        try {
            request.writeInterfaceToken(IFACE);
            request.writeInt32(0);
            request.writeInt8Vector(msg);
            hook.transact(TRANSACTION_OEM_HOOK_RAW_REQUEST, request, new HwParcel(),
                    IHwBinder.FLAG_ONEWAY);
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
