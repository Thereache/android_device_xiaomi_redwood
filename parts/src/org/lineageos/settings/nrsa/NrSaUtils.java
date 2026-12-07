/*
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.nrsa;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.HwBinder;
import android.os.HwParcel;
import android.os.IBinder;
import android.os.IHwBinder;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.util.Log;

import androidx.preference.PreferenceManager;

import org.lineageos.settings.R;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;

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
 * turned on together with SA.
 *
 * Airtel's MBN also has no IMS settings for NR, so IMS never registers there. For an
 * Airtel SIM the IMS items of Airtel's MBN for the Moto Edge 70 Fusion, which has
 * VoNR on Airtel, are written to the modem file system with Xiaomi's EFS write hook.
 * The modem reads them when it starts, so they take effect after a restart.
 *
 * The modem keeps all of this until the carrier configuration is applied again, for
 * example after a SIM change, so the choice is applied again at every boot.
 */
public final class NrSaUtils {

    private static final String TAG = "NrSaUtils";

    static final String PREF_PREFIX = "nr_sa_slot_";

    private static final String IFACE = "vendor.qti.hardware.radio.qcrilhook@1.0::IQtiOemHook";
    private static final int TRANSACTION_OEM_HOOK_RAW_REQUEST = 2;
    private static final int HOOK_SA_NSA_SWITCH_STATE_REQ = 0x8029e;
    private static final int HOOK_SET_NR5G_FULL_VOICE_REQ = 0x802ac;
    private static final int HOOK_XIAOMI_OEM_COMMON = 0x802aa;
    private static final int XIAOMI_EFS_WRITE = 5;
    private static final int MODE_SA_AND_NSA = 0;
    private static final int MODE_SA_OFF = 1;

    private static final int CARRIER_ID_AIRTEL = 1961;

    private static final String IMS_DIR = "/nv/item_files/ims/";
    private static final String MMODE_DIR = "/nv/item_files/modem/mmode/";
    private static final int[] AIRTEL_IMS_RES = {
            R.raw.airtel_qp_ims_service_enablement_config,
            R.raw.airtel_qp_ims_reg_config_db,
            R.raw.airtel_qp_ims_common_config,
            R.raw.airtel_imsvoicedynamicconfig,
    };
    private static final String[] AIRTEL_IMS_FILES = {
            "qp_ims_service_enablement_config",
            "qp_ims_reg_config_db",
            "qp_ims_common_config",
            "IMSVoiceDynamicConfig",
    };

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
                    setEnabled(context, slot, prefs.getBoolean(key, false));
                }
            }
        }, TAG).start();
    }

    /** Whether the SIM in the slot is Airtel, which needs its IMS settings written for VoNR. */
    static boolean isAirtel(Context context, int slot) {
        SubscriptionManager sm = context.getSystemService(SubscriptionManager.class);
        SubscriptionInfo sub = sm.getActiveSubscriptionInfoForSimSlotIndex(slot);
        if (sub == null) {
            return false;
        }
        CharSequence name = sub.getCarrierName();
        return sub.getCarrierId() == CARRIER_ID_AIRTEL || (name != null
                && name.toString().toLowerCase(Locale.ROOT).contains("airtel"));
    }

    /** Sends the requests to the RIL instance of the slot. Returns false if they could not be sent. */
    static boolean setEnabled(Context context, int slot, boolean enabled) {
        try {
            IHwBinder hook = HwBinder.getService(IFACE, "oemhook" + slot);
            if (enabled && isAirtel(context, slot)) {
                for (int i = 0; i < AIRTEL_IMS_RES.length; i++) {
                    efsWrite(hook, slot, IMS_DIR + AIRTEL_IMS_FILES[i],
                            readRaw(context, AIRTEL_IMS_RES[i]));
                }
                efsWrite(hook, slot, MMODE_DIR + "nr5g_full_voice_support", new byte[] { 1 });
                efsWrite(hook, slot, MMODE_DIR + "nr5g_emc_support", new byte[] { 1 });
            }
            sendHook(hook, HOOK_SA_NSA_SWITCH_STATE_REQ,
                    ints(enabled ? MODE_SA_AND_NSA : MODE_SA_OFF));
            // The RIL reads the state from the second word when there are two.
            sendHook(hook, HOOK_SET_NR5G_FULL_VOICE_REQ, ints(0, enabled ? 1 : 0));
            Log.i(TAG, "Slot " + slot + ": 5G SA and NR voice " + (enabled ? "on" : "off"));
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Slot " + slot + ": failed to send the SA requests", e);
            return false;
        }
    }

    private static byte[] readRaw(Context context, int res) throws IOException {
        try (InputStream in = context.getResources().openRawResource(res)) {
            return in.readAllBytes();
        }
    }

    /** Xiaomi's EFS write: type, subscription, path length and path, data length and data. */
    private static void efsWrite(IHwBinder hook, int sub, String path, byte[] data)
            throws Exception {
        byte[] p = (path + "\0").getBytes(StandardCharsets.US_ASCII);
        ArrayList<Byte> payload = new ArrayList<>(16 + p.length + data.length);
        addInt(payload, XIAOMI_EFS_WRITE);
        addInt(payload, sub);
        addInt(payload, p.length);
        for (byte b : p) {
            payload.add(b);
        }
        addInt(payload, data.length);
        for (byte b : data) {
            payload.add(b);
        }
        sendHook(hook, HOOK_XIAOMI_OEM_COMMON, payload);
        // The RIL handles the requests one at a time; give each write room to finish.
        Thread.sleep(500);
    }

    private static ArrayList<Byte> ints(int... values) {
        ArrayList<Byte> list = new ArrayList<>(4 * values.length);
        for (int value : values) {
            addInt(list, value);
        }
        return list;
    }

    private static void sendHook(IHwBinder hook, int id, ArrayList<Byte> payload)
            throws Exception {
        byte[] magic = "QOEMHOOK".getBytes(StandardCharsets.US_ASCII);
        ArrayList<Byte> msg = new ArrayList<>(magic.length + 8 + payload.size());
        for (byte b : magic) {
            msg.add(b);
        }
        addInt(msg, id);
        addInt(msg, payload.size());
        msg.addAll(payload);

        HwParcel request = new HwParcel();
        try {
            request.writeInterfaceToken(IFACE);
            request.writeInt32(0);
            request.writeInt8Vector(msg);
            // HIDL and binder share the oneway flag (1); IHwBinder.FLAG_ONEWAY
            // is not in the Evolution X framework
            hook.transact(TRANSACTION_OEM_HOOK_RAW_REQUEST, request, new HwParcel(),
                    IBinder.FLAG_ONEWAY);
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
