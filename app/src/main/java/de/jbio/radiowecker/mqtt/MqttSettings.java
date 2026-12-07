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

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

import de.jbio.radiowecker.Settings;

/**
 * Preference keys of the MQTT settings (see preferences_mqtt.xml) and access to them.
 * <p>
 * The password is stored in plain text in a separate preferences file, so that it is not
 * part of the settings export. Runtime data (published alarm ids, last charging
 * recommendation) is kept in another file.
 */
public final class MqttSettings {

    public static final String KEY_ENABLED = "mqttEnabled";
    public static final String KEY_STATUS = "mqttStatus";
    public static final String KEY_HOST = "mqttHost";
    public static final String KEY_PORT = "mqttPort";
    public static final String KEY_TLS = "mqttTls";
    public static final String KEY_USERNAME = "mqttUsername";
    public static final String KEY_PASSWORD = "mqttPassword";
    public static final String KEY_CLIENT_ID = "mqttClientId";
    public static final String KEY_BASE_TOPIC = "mqttBaseTopic";
    public static final String KEY_DISCOVERY = "mqttDiscovery";
    public static final String KEY_DISCOVERY_PREFIX = "mqttDiscoveryPrefix";
    public static final String KEY_INTERVAL = "mqttInterval";
    public static final String KEY_SINGLE_TOPICS = "mqttSingleTopics";
    public static final String KEY_CHARGE_LOWER = "mqttChargeLower";
    public static final String KEY_CHARGE_UPPER = "mqttChargeUpper";

    static final String CREDENTIALS_PREFS = "mqtt_credentials";
    private static final String RUNTIME_PREFS = "mqtt_runtime";
    private static final String KEY_PUBLISHED_ALARM_IDS = "publishedAlarmIds";
    private static final String KEY_CHARGE_RECOMMENDATION = "chargeRecommendation";

    private MqttSettings() {
    }

    public static boolean isEnabled(@NonNull Context context) {
        return prefs(context).getBoolean(KEY_ENABLED, false);
    }

    /**
     * Reads the settings. Writes the default client id and base topic on first use.
     * Performs disk I/O, do not call on the main thread.
     */
    @NonNull
    public static MqttConfig load(@NonNull Context context) {
        SharedPreferences prefs = prefs(context);
        ensureDefaults(prefs);
        int port = MqttConfig.parsePort(prefs.getString(KEY_PORT, null));
        int interval = MqttConfig.parseInterval(prefs.getString(KEY_INTERVAL, null));
        int lower = MqttConfig.parsePercent(prefs.getString(KEY_CHARGE_LOWER, null));
        int upper = MqttConfig.parsePercent(prefs.getString(KEY_CHARGE_UPPER, null));
        return new MqttConfig.Builder()
                .setEnabled(prefs.getBoolean(KEY_ENABLED, false))
                .setHost(prefs.getString(KEY_HOST, ""))
                .setPort((port > 0) ? port : MqttConfig.DEFAULT_PORT)
                .setTls(prefs.getBoolean(KEY_TLS, false))
                .setCredentials(prefs.getString(KEY_USERNAME, ""), loadPassword(context))
                .setClientId(prefs.getString(KEY_CLIENT_ID, ""))
                .setBaseTopic(prefs.getString(KEY_BASE_TOPIC, ""))
                .setDiscovery(prefs.getBoolean(KEY_DISCOVERY, true),
                        prefs.getString(KEY_DISCOVERY_PREFIX,
                                MqttConfig.DEFAULT_DISCOVERY_PREFIX))
                .setIntervalSeconds((interval >= 0) ? interval
                        : MqttConfig.DEFAULT_INTERVAL_SECONDS)
                .setSingleTopics(prefs.getBoolean(KEY_SINGLE_TOPICS, true))
                .setChargeLimits((lower >= 0) ? lower : MqttConfig.DEFAULT_CHARGE_LOWER,
                        (upper >= 0) ? upper : MqttConfig.DEFAULT_CHARGE_UPPER)
                .build();
    }

    /**
     * Stores a unique client id and the default base topic if they are not set yet.
     */
    public static void ensureDefaults(@NonNull SharedPreferences prefs) {
        SharedPreferences.Editor editor = prefs.edit();
        boolean changed = false;
        if (prefs.getString(KEY_CLIENT_ID, "").trim().isEmpty()) {
            String suffix = String.format(Locale.ROOT, "%06x", new Random().nextInt(0x1000000));
            editor.putString(KEY_CLIENT_ID, MqttConfig.defaultClientId(Build.MODEL, suffix));
            changed = true;
        }
        if (prefs.getString(KEY_BASE_TOPIC, "").trim().isEmpty()) {
            editor.putString(KEY_BASE_TOPIC, MqttConfig.defaultBaseTopic(Build.MODEL));
            changed = true;
        }
        if (changed) {
            editor.apply();
        }
    }

    @NonNull
    static SharedPreferences credentials(@NonNull Context context) {
        return context.getSharedPreferences(CREDENTIALS_PREFS, Context.MODE_PRIVATE);
    }

    @NonNull
    private static String loadPassword(@NonNull Context context) {
        String password = credentials(context).getString(KEY_PASSWORD, "");
        return (password != null) ? password : "";
    }

    /**
     * @return the alarm ids published last time, to remove retained messages of alarms
     * that were deleted meanwhile.
     */
    @NonNull
    static Set<Long> loadPublishedAlarmIds(@NonNull Context context) {
        Set<Long> ids = new TreeSet<>();
        String value = runtime(context).getString(KEY_PUBLISHED_ALARM_IDS, "");
        if (value == null || value.isEmpty()) return ids;
        for (String part : value.split(",")) {
            try {
                ids.add(Long.parseLong(part.trim()));
            } catch (NumberFormatException e) {
                // ignore corrupt entries, they are rewritten with the next publication
            }
        }
        return ids;
    }

    static void savePublishedAlarmIds(@NonNull Context context, @NonNull Set<Long> ids) {
        StringBuilder value = new StringBuilder();
        for (Long id : ids) {
            if (value.length() > 0) {
                value.append(',');
            }
            value.append(id);
        }
        runtime(context).edit().putString(KEY_PUBLISHED_ALARM_IDS, value.toString()).apply();
    }

    @Nullable
    static Boolean loadChargeRecommendation(@NonNull Context context) {
        SharedPreferences prefs = runtime(context);
        if (!prefs.contains(KEY_CHARGE_RECOMMENDATION)) return null;
        return prefs.getBoolean(KEY_CHARGE_RECOMMENDATION, false);
    }

    static void saveChargeRecommendation(@NonNull Context context, @Nullable Boolean value) {
        SharedPreferences.Editor editor = runtime(context).edit();
        if (value == null) {
            editor.remove(KEY_CHARGE_RECOMMENDATION);
        } else {
            editor.putBoolean(KEY_CHARGE_RECOMMENDATION, value);
        }
        editor.apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(Settings.PREFS_KEY, Context.MODE_PRIVATE);
    }

    private static SharedPreferences runtime(Context context) {
        return context.getSharedPreferences(RUNTIME_PREFS, Context.MODE_PRIVATE);
    }
}
