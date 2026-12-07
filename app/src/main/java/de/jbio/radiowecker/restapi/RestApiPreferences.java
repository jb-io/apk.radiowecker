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

package de.jbio.radiowecker.restapi;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.preference.EditTextPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import de.jbio.radiowecker.LocalNetworkPermission;
import de.jbio.radiowecker.R;
import de.jbio.radiowecker.Utility;
import de.jbio.radiowecker.integrations.IntegrationService;

/**
 * Wires up the REST API preference screen (preferences_rest_api.xml): port validation,
 * permissions, (re)starting the service and the display of the reachable URLs.
 */
public final class RestApiPreferences {

    private static final int PERMISSION_REQUEST_CODE = 1038;
    /** Time for the service to (re)bind the port before the status is shown. */
    private static final long STATUS_REFRESH_DELAY_MILLIS = 1500;

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final ExecutorService EXECUTOR =
            Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(runnable, RestApiPreferences.class.getSimpleName());
                thread.setDaemon(true);
                return thread;
            });

    private RestApiPreferences() {
    }

    public static void setup(@NonNull PreferenceFragmentCompat fragment) {
        Preference enabled = fragment.findPreference(RestApiSettings.KEY_ENABLED);
        if (enabled != null) {
            enabled.setOnPreferenceChangeListener((pref, newValue) -> {
                if (Boolean.TRUE.equals(newValue)) {
                    requestPermissions(fragment.getActivity());
                }
                applyAfterSave(fragment);
                return true;
            });
        }

        EditTextPreference port = fragment.findPreference(RestApiSettings.KEY_PORT);
        if (port != null) {
            port.setOnBindEditTextListener(editText -> {
                editText.setInputType(InputType.TYPE_CLASS_NUMBER);
                editText.setSingleLine(true);
            });
            port.setOnPreferenceChangeListener((pref, newValue) -> {
                if (RestApiSettings.parsePort(String.valueOf(newValue)) < 0) {
                    Toast.makeText(fragment.requireContext(), R.string.rest_api_port_invalid,
                            Toast.LENGTH_LONG).show();
                    return false;
                }
                applyAfterSave(fragment);
                return true;
            });
        }

        Preference localOnly = fragment.findPreference(RestApiSettings.KEY_LOCAL_NETWORK_ONLY);
        if (localOnly != null) {
            localOnly.setOnPreferenceChangeListener((pref, newValue) -> {
                applyAfterSave(fragment);
                return true;
            });
        }
        refreshAddress(fragment);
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
            refreshAddress(fragment);
            MAIN_HANDLER.postDelayed(() -> refreshAddress(fragment), STATUS_REFRESH_DELAY_MILLIS);
        });
    }

    private static void requestPermissions(Activity activity) {
        if (activity == null) return;
        List<String> permissions = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN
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

    private static void refreshAddress(PreferenceFragmentCompat fragment) {
        Preference address = fragment.findPreference(RestApiSettings.KEY_ADDRESS);
        Context context = fragment.getContext();
        if (address == null || context == null || !fragment.isAdded()) return;
        Context appContext = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            RestApiSettings settings = RestApiSettings.load(appContext);
            String summary = settings.enabled ? buildAddressSummary(appContext, settings) : null;
            MAIN_HANDLER.post(() -> {
                if (!fragment.isAdded()) return;
                address.setVisible(settings.enabled);
                address.setSummary(summary);
            });
        });
    }

    /** Lists network interfaces, do not call on the main thread. */
    private static String buildAddressSummary(Context context, RestApiSettings settings) {
        List<String> lines = new ArrayList<>();
        String error = RestApiStatus.getError();
        if (error != null) {
            lines.add(context.getString(R.string.rest_api_error, error));
        } else {
            int runningPort = RestApiStatus.getRunningPort();
            int port = (runningPort > 0) ? runningPort : settings.port;
            List<String> urls = NetworkAddresses.buildUrls(
                    NetworkAddresses.getDeviceAddresses(), port
            );
            if (urls.isEmpty()) {
                lines.add(context.getString(R.string.rest_api_address_none));
            } else {
                lines.addAll(urls);
            }
        }
        if (LocalNetworkPermission.isMissing(context)) {
            lines.add(context.getString(R.string.rest_api_permission_missing));
        }
        return String.join("\n", lines);
    }
}
