/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.settings.dcdimming;

import android.content.res.Resources;
import android.os.Bundle;

import androidx.preference.Preference;
import androidx.preference.PreferenceFragment;
import androidx.preference.SwitchPreference;

import org.lineageos.settings.R;
import org.lineageos.settings.widget.SeekBarPreference;

public class DcDimmingFragment extends PreferenceFragment
        implements Preference.OnPreferenceChangeListener {

    private SwitchPreference mToggle;
    private SeekBarPreference mThreshold;
    // The slider starts at 0, so its progress is the percent minus this
    private int mMinPercent;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        addPreferencesFromResource(R.xml.dc_dimming_settings);
        Resources res = getResources();
        mMinPercent = res.getInteger(R.integer.dc_dimming_threshold_min_percent);
        int maxPercent = res.getInteger(R.integer.dc_dimming_threshold_max_percent);
        int percent = DcDimmingUtils.getThresholdPercent(
                res.getInteger(R.integer.dc_dimming_threshold_default_percent));
        percent = Math.max(mMinPercent, Math.min(maxPercent, percent));

        mToggle = findPreference(DcDimmingUtils.PREF_DC_DIMMING);
        mToggle.setChecked(DcDimmingUtils.isEnabled());
        mToggle.setOnPreferenceChangeListener(this);

        mThreshold = findPreference(DcDimmingUtils.PREF_THRESHOLD);
        mThreshold.setMax(maxPercent - mMinPercent);
        mThreshold.setProgress(percent - mMinPercent);
        mThreshold.setEnabled(mToggle.isChecked());
        mThreshold.setOnPreferenceChangeListener(this);
        updateThresholdSummary(percent);
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (preference == mToggle) {
            boolean enabled = (Boolean) newValue;
            if (!DcDimmingUtils.setEnabled(getContext(), enabled)) {
                return false;
            }
            mThreshold.setEnabled(enabled);
        } else if (preference == mThreshold) {
            int percent = (Integer) newValue + mMinPercent;
            if (!DcDimmingUtils.setThresholdPercent(getContext(), percent)) {
                return false;
            }
            updateThresholdSummary(percent);
        }
        return true;
    }

    private void updateThresholdSummary(int percent) {
        mThreshold.setSummary(getString(R.string.dc_dimming_threshold_summary, percent));
    }
}
