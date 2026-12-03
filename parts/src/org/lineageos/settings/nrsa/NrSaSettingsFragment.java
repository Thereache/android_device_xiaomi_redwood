/*
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.nrsa;

import android.content.Context;
import android.os.Bundle;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.widget.Toast;

import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragment;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreference;

import org.lineageos.settings.R;

import java.util.List;

public class NrSaSettingsFragment extends PreferenceFragment
        implements Preference.OnPreferenceChangeListener {

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        addPreferencesFromResource(R.xml.nr_sa_settings);
    }

    @Override
    public void onResume() {
        super.onResume();
        buildSimList();
    }

    private void buildSimList() {
        Context context = getContext();
        PreferenceCategory sims = findPreference("nr_sa_sims");
        sims.removeAll();

        SubscriptionManager sm = context.getSystemService(SubscriptionManager.class);
        List<SubscriptionInfo> subs = sm.getActiveSubscriptionInfoList();
        if (subs == null || subs.isEmpty()) {
            Preference none = new Preference(context);
            none.setTitle(R.string.nr_sa_no_sim);
            none.setSelectable(false);
            sims.addPreference(none);
            return;
        }

        for (SubscriptionInfo sub : subs) {
            int slot = sub.getSimSlotIndex();
            SwitchPreference pref = new SwitchPreference(context);
            pref.setKey(NrSaUtils.prefKey(slot));
            pref.setPersistent(true);
            pref.setTitle(context.getString(R.string.nr_sa_sim_title, slot + 1,
                    sub.getDisplayName()));
            pref.setSummaryOn(R.string.nr_sa_summary_on);
            pref.setSummaryOff(R.string.nr_sa_summary_off);
            pref.setOnPreferenceChangeListener(this);
            sims.addPreference(pref);
        }
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        int slot = Integer.parseInt(preference.getKey().substring(NrSaUtils.PREF_PREFIX.length()));
        boolean enabled = (Boolean) newValue;
        if (!NrSaUtils.setEnabled(slot, enabled)) {
            Toast.makeText(getContext(), R.string.nr_sa_failed, Toast.LENGTH_SHORT).show();
            return false;
        }
        return true;
    }
}
