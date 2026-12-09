/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.dcdimming;

import android.os.Bundle;

import androidx.preference.Preference;
import androidx.preference.PreferenceFragment;
import androidx.preference.SwitchPreference;

import org.lineageos.settings.R;

public class DcDimmingFragment extends PreferenceFragment
        implements Preference.OnPreferenceChangeListener {

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        addPreferencesFromResource(R.xml.dc_dimming_settings);
        SwitchPreference toggle = findPreference(DcDimmingUtils.PREF_DC_DIMMING);
        toggle.setChecked(DcDimmingUtils.isEnabled());
        toggle.setOnPreferenceChangeListener(this);
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        DcDimmingUtils.setEnabled(getContext(), (Boolean) newValue);
        return true;
    }
}
