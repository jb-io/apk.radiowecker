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

package de.jbio.radiowecker.webhooks;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import de.jbio.radiowecker.Settings;
import de.jbio.radiowecker.alarmevents.AlarmEvent;

/**
 * Preference keys of the webhook settings (see preferences_webhooks.xml).
 */
public final class WebhookSettings {

    public static final String KEY_ENABLED = "webhooksEnabled";
    public static final String KEY_METHOD = "webhookMethod";
    public static final String KEY_TEST = "webhookTest";
    private static final String KEY_URL_PREFIX = "webhookUrl_";

    private WebhookSettings() {
    }

    /**
     * @return the preference key of the URL for the event type,
     * e.g. "webhookUrl_alarm_started".
     */
    @NonNull
    public static String urlKey(@NonNull AlarmEvent.Type type) {
        return KEY_URL_PREFIX + type.key();
    }

    /** Reads the preferences. Must not be called on the main thread during alarms. */
    @NonNull
    public static WebhookConfig load(@NonNull Context context) {
        SharedPreferences prefs = context.getSharedPreferences(Settings.PREFS_KEY, 0);
        WebhookConfig config = new WebhookConfig(
                prefs.getBoolean(KEY_ENABLED, false),
                WebhookConfig.Method.parse(prefs.getString(KEY_METHOD, null))
        );
        for (AlarmEvent.Type type : AlarmEvent.Type.values()) {
            config.setUrl(type, prefs.getString(urlKey(type), null));
        }
        return config;
    }
}
