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

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import de.jbio.radiowecker.Settings;

/**
 * Preference keys and values of the REST API settings (see preferences_rest_api.xml).
 */
public final class RestApiSettings {

    public static final String KEY_ENABLED = "restApiEnabled";
    public static final String KEY_PORT = "restApiPort";
    public static final String KEY_LOCAL_NETWORK_ONLY = "restApiLocalNetworkOnly";
    public static final String KEY_ADDRESS = "restApiAddress";

    public static final int DEFAULT_PORT = 8080;
    public static final int MIN_PORT = 1024;
    public static final int MAX_PORT = 65535;

    public final boolean enabled;
    public final int port;
    public final boolean localNetworkOnly;

    public RestApiSettings(boolean enabled, int port, boolean localNetworkOnly) {
        this.enabled = enabled;
        this.port = port;
        this.localNetworkOnly = localNetworkOnly;
    }

    @NonNull
    public static RestApiSettings load(@NonNull Context context) {
        SharedPreferences prefs = context.getSharedPreferences(Settings.PREFS_KEY, 0);
        int port = parsePort(prefs.getString(KEY_PORT, null));
        return new RestApiSettings(
                prefs.getBoolean(KEY_ENABLED, false),
                (port > 0) ? port : DEFAULT_PORT,
                prefs.getBoolean(KEY_LOCAL_NETWORK_ONLY, true)
        );
    }

    public static boolean isEnabled(@NonNull Context context) {
        SharedPreferences prefs = context.getSharedPreferences(Settings.PREFS_KEY, 0);
        return prefs.getBoolean(KEY_ENABLED, false);
    }

    /**
     * @return the port or -1 if the value is not a number between 1024 and 65535.
     */
    public static int parsePort(@Nullable String value) {
        if (value == null) return -1;
        String text = value.trim();
        if (text.isEmpty() || text.length() > 5) return -1;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) < '0' || text.charAt(i) > '9') return -1;
        }
        int port = Integer.parseInt(text);
        return (port >= MIN_PORT && port <= MAX_PORT) ? port : -1;
    }
}
