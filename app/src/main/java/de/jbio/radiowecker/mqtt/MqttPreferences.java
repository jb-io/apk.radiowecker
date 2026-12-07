/*
 * Radiowecker
 * Copyright (C) 2026 The Radiowecker contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package de.jbio.radiowecker.mqtt;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.preference.EditTextPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import de.jbio.radiowecker.LocalNetworkPermission;
import de.jbio.radiowecker.R;
import de.jbio.radiowecker.Settings;
import de.jbio.radiowecker.Utility;
import de.jbio.radiowecker.integrations.IntegrationService;
import de.jbio.radiowecker.radiostreamapi.LocalNetworkAddress;

/**
 * Wires up the MQTT preference screen (preferences_mqtt.xml): input validation, the
 * password stored outside the regular preferences, permissions, (re)starting the service
 * and the connection status.
 */
public final class MqttPreferences {

    private static final int PERMISSION_REQUEST_CODE = 1039;
    /** The connection is established asynchronously, refresh the status a few times. */
    private static final long[] STATUS_REFRESH_DELAYS_MILLIS = {1_000, 3_000, 8_000, 20_000};

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private MqttPreferences() {
    }

    public static void setup(@NonNull PreferenceFragmentCompat fragment) {
        Context context = fragment.requireContext();
        SharedPreferences prefs = context.getSharedPreferences(Settings.PREFS_KEY, 0);
        MqttSettings.ensureDefaults(prefs);
        setText(fragment, MqttSettings.KEY_CLIENT_ID,
                prefs.getString(MqttSettings.KEY_CLIENT_ID, ""));
        setText(fragment, MqttSettings.KEY_BASE_TOPIC,
                prefs.getString(MqttSettings.KEY_BASE_TOPIC, ""));

        Preference enabled = fragment.findPreference(MqttSettings.KEY_ENABLED);
        if (enabled != null) {
            enabled.setOnPreferenceChangeListener((pref, newValue) -> {
                if (Boolean.TRUE.equals(newValue)) {
                    requestPermissions(fragment.getActivity(),
                            prefs.getString(MqttSettings.KEY_HOST, ""));
                }
                applyAfterSave(fragment);
                return true;
            });
        }
        setupHost(fragment, prefs);
        setupText(fragment, MqttSettings.KEY_PORT, InputType.TYPE_CLASS_NUMBER,
                value -> MqttConfig.parsePort(value) > 0);
        setupText(fragment, MqttSettings.KEY_USERNAME, InputType.TYPE_CLASS_TEXT,
                value -> true);
        setupPassword(fragment);
        setupText(fragment, MqttSettings.KEY_CLIENT_ID, InputType.TYPE_CLASS_TEXT,
                MqttConfig::isValidClientId);
        setupText(fragment, MqttSettings.KEY_BASE_TOPIC, InputType.TYPE_CLASS_TEXT,
                MqttConfig::isValidTopic);
        setupText(fragment, MqttSettings.KEY_DISCOVERY_PREFIX, InputType.TYPE_CLASS_TEXT,
                MqttConfig::isValidTopic);
        setupText(fragment, MqttSettings.KEY_INTERVAL, InputType.TYPE_CLASS_NUMBER,
                value -> MqttConfig.parseInterval(value) >= 0);
        setupText(fragment, MqttSettings.KEY_CHARGE_LOWER, InputType.TYPE_CLASS_NUMBER,
                value -> isValidChargeLimits(prefs, value, null));
        setupText(fragment, MqttSettings.KEY_CHARGE_UPPER, InputType.TYPE_CLASS_NUMBER,
                value -> isValidChargeLimits(prefs, null, value));
        for (String key : new String[]{MqttSettings.KEY_TLS, MqttSettings.KEY_DISCOVERY,
                MqttSettings.KEY_SINGLE_TOPICS}) {
            Preference preference = fragment.findPreference(key);
            if (preference != null) {
                preference.setOnPreferenceChangeListener((pref, newValue) -> {
                    applyAfterSave(fragment);
                    return true;
                });
            }
        }
        refreshStatus(fragment);
    }

    private static void setupHost(PreferenceFragmentCompat fragment, SharedPreferences prefs) {
        setupText(fragment, MqttSettings.KEY_HOST, InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_VARIATION_URI,
                value -> {
                    if (!MqttConfig.isValidHost(value)) return false;
                    if (prefs.getBoolean(MqttSettings.KEY_ENABLED, false)) {
                        requestPermissions(fragment.getActivity(), value);
                    }
                    return true;
                });
    }

    /**
     * The password is not persisted by the preference itself (see
     * {@link MqttSettings#CREDENTIALS_PREFS}), and only its presence is shown.
     */
    private static void setupPassword(PreferenceFragmentCompat fragment) {
        EditTextPreference password = fragment.findPreference(MqttSettings.KEY_PASSWORD);
        if (password == null) return;
        SharedPreferences credentials = MqttSettings.credentials(fragment.requireContext());
        password.setText(credentials.getString(MqttSettings.KEY_PASSWORD, ""));
        password.setSummaryProvider(pref -> fragment.getString(
                Utility.isEmpty(((EditTextPreference) pref).getText())
                        ? R.string.mqtt_password_not_set : R.string.mqtt_password_set));
        password.setOnBindEditTextListener(editText -> {
            editText.setInputType(
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
            );
            editText.setSingleLine(true);
        });
        password.setOnPreferenceChangeListener((pref, newValue) -> {
            String value = (newValue != null) ? newValue.toString() : "";
            credentials.edit().putString(MqttSettings.KEY_PASSWORD, value).apply();
            applyAfterSave(fragment);
            return true;
        });
    }

    private static void setupText(PreferenceFragmentCompat fragment, String key, int inputType,
                                  Predicate<String> validator) {
        EditTextPreference preference = fragment.findPreference(key);
        if (preference == null) return;
        preference.setOnBindEditTextListener(editText -> {
            editText.setInputType(inputType);
            editText.setSingleLine(true);
        });
        preference.setOnPreferenceChangeListener((pref, newValue) -> {
            String value = (newValue != null) ? newValue.toString().trim() : "";
            if (!validator.test(value)) {
                String text = fragment.getString(R.string.mqtt_invalid_value, pref.getTitle());
                Toast.makeText(fragment.requireContext(), text, Toast.LENGTH_LONG).show();
                return false;
            }
            applyAfterSave(fragment);
            return true;
        });
    }

    private static boolean isValidChargeLimits(SharedPreferences prefs, @Nullable String lower,
                                               @Nullable String upper) {
        int lowerValue = MqttConfig.parsePercent((lower != null) ? lower
                : prefs.getString(MqttSettings.KEY_CHARGE_LOWER, null));
        int upperValue = MqttConfig.parsePercent((upper != null) ? upper
                : prefs.getString(MqttSettings.KEY_CHARGE_UPPER, null));
        if (lowerValue < 0) {
            lowerValue = MqttConfig.DEFAULT_CHARGE_LOWER;
        }
        if (upperValue < 0) {
            upperValue = MqttConfig.DEFAULT_CHARGE_UPPER;
        }
        boolean changedValueValid = MqttConfig.parsePercent((lower != null) ? lower : upper) >= 0;
        return changedValueValid && MqttConfig.isValidChargeLimits(lowerValue, upperValue);
    }

    private static void setText(PreferenceFragmentCompat fragment, String key,
                                @Nullable String value) {
        EditTextPreference preference = fragment.findPreference(key);
        if (preference != null && value != null) {
            preference.setText(value);
        }
    }

    /**
     * Change listeners run before the new value is persisted, thus the service is updated
     * afterwards.
     */
    private static void applyAfterSave(PreferenceFragmentCompat fragment) {
        MAIN_HANDLER.post(() -> {
            Context context = fragment.getContext();
            if (context == null) return;
            IntegrationService.update(context);
            refreshStatus(fragment);
            for (long delay : STATUS_REFRESH_DELAYS_MILLIS) {
                MAIN_HANDLER.postDelayed(() -> refreshStatus(fragment), delay);
            }
        });
    }

    private static void requestPermissions(@Nullable Activity activity, @Nullable String host) {
        if (activity == null) return;
        List<String> permissions = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN
                && LocalNetworkAddress.isLocalHost(host)
                && LocalNetworkPermission.isMissing(activity)) {
            permissions.add(Manifest.permission.ACCESS_LOCAL_NETWORK);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && !Utility.hasPermission(activity, Manifest.permission.POST_NOTIFICATIONS)) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (permissions.isEmpty()) return;
        ActivityCompat.requestPermissions(
                activity, permissions.toArray(new String[0]), PERMISSION_REQUEST_CODE
        );
    }

    private static void refreshStatus(PreferenceFragmentCompat fragment) {
        Preference status = fragment.findPreference(MqttSettings.KEY_STATUS);
        Context context = fragment.getContext();
        if (status == null || context == null || !fragment.isAdded()) return;
        boolean enabled = MqttSettings.isEnabled(context);
        status.setVisible(enabled);
        if (enabled) {
            status.setSummary(buildStatusSummary(context));
        }
    }

    private static String buildStatusSummary(Context context) {
        List<String> lines = new ArrayList<>();
        String detail = MqttStatus.getDetail();
        switch (MqttStatus.getState()) {
            case CONNECTED:
                lines.add(context.getString(R.string.mqtt_status_connected, detail));
                break;
            case CONNECTING:
                lines.add(context.getString(R.string.mqtt_status_connecting, detail));
                break;
            case DISCONNECTED:
                lines.add(context.getString(R.string.mqtt_status_disconnected, detail));
                break;
            case CONFIG_ERROR:
                lines.add(context.getString(R.string.mqtt_status_invalid_setting,
                        describeProblem(context, detail)));
                break;
            default:
                lines.add(context.getString(R.string.mqtt_status_stopped));
                break;
        }
        String host = context.getSharedPreferences(Settings.PREFS_KEY, 0)
                .getString(MqttSettings.KEY_HOST, "");
        if (LocalNetworkAddress.isLocalHost(host) && LocalNetworkPermission.isMissing(context)) {
            lines.add(context.getString(R.string.mqtt_permission_missing));
        }
        return String.join("\n", lines);
    }

    private static String describeProblem(Context context, @Nullable String detail) {
        if (detail == null) return "";
        MqttConfig.Problem problem;
        try {
            problem = MqttConfig.Problem.valueOf(detail);
        } catch (IllegalArgumentException e) {
            return detail;
        }
        switch (problem) {
            case HOST:
                return context.getString(R.string.mqtt_host);
            case PORT:
                return context.getString(R.string.mqtt_port);
            case CLIENT_ID:
                return context.getString(R.string.mqtt_client_id);
            case BASE_TOPIC:
                return context.getString(R.string.mqtt_base_topic);
            case DISCOVERY_PREFIX:
                return context.getString(R.string.mqtt_discovery_prefix);
            default:
                return context.getString(R.string.mqtt_charge_lower) + " / "
                        + context.getString(R.string.mqtt_charge_upper);
        }
    }
}
