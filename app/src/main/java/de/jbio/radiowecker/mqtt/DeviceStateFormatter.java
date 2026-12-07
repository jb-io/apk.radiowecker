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

import android.os.BatteryManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Converts a {@link DeviceState} to the JSON of {@code <base>/state} and to single value
 * topics. Field names (snake_case) and the flattening rules are the same as in the Device
 * Info MQTT app. Plain Java (the BatteryManager constants are inlined by the compiler).
 */
public final class DeviceStateFormatter {

    private final ZoneId zoneId;

    public DeviceStateFormatter(@NonNull ZoneId zoneId) {
        this.zoneId = zoneId;
    }

    @NonNull
    public JsonObject toJson(@NonNull DeviceState state) {
        JsonObject json = new JsonObject();
        json.addProperty("timestamp", formatTimestamp(state.timestampMillis));
        json.addProperty("trigger", String.join(",", state.triggers));
        json.addProperty("soc", state.soc);
        json.addProperty("display_on", state.displayOn);
        json.addProperty("charging", state.charging);
        json.addProperty("charge_status", state.chargeStatus);
        json.addProperty("power_source", state.powerSource);
        json.addProperty("usb_power", "usb".equals(state.powerSource));
        json.addProperty("uptime_s", state.uptimeSeconds);
        json.addProperty("uptime", formatUptime(state.uptimeSeconds));
        json.addProperty("charge_recommended", state.chargeRecommended);
        JsonObject limits = new JsonObject();
        limits.addProperty("lower", state.chargeLower);
        limits.addProperty("upper", state.chargeUpper);
        json.add("charge_limits", limits);
        json.addProperty("temperature_c", state.temperatureC);
        json.addProperty("voltage_mv", state.voltageMv);
        json.addProperty("radio_playing", state.radioPlaying);
        json.addProperty("radio_station", state.radioStation);
        json.addProperty("radio_title", state.radioTitle);
        json.addProperty("alarm_ringing", state.alarmRinging);
        json.addProperty("ringing_alarm_id", state.ringingAlarmId);
        json.addProperty("next_alarm", state.nextAlarm);
        json.addProperty("next_alarm_id", state.nextAlarmId);
        json.addProperty("app_version", state.appVersion);
        return json;
    }

    /**
     * Single value topics: every field on its own topic, nested objects become sub-topics
     * ("charge_limits/lower"), null is sent as "null".
     *
     * @return pairs of topic path (relative to the base topic) and payload.
     */
    @NonNull
    public static List<String[]> flatten(@NonNull JsonObject json) {
        List<String[]> result = new ArrayList<>();
        flatten(json, "", result);
        return result;
    }

    private static void flatten(JsonObject json, String prefix, List<String[]> result) {
        for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
            String path = prefix + entry.getKey();
            JsonElement value = entry.getValue();
            if (value.isJsonObject()) {
                flatten(value.getAsJsonObject(), path + "/", result);
            } else if (value.isJsonNull()) {
                result.add(new String[]{path, "null"});
            } else if (value.isJsonPrimitive()) {
                result.add(new String[]{path, value.getAsString()});
            } else {
                result.add(new String[]{path, value.toString()});
            }
        }
    }

    /**
     * Copies ringing state and next alarm from the REST API status JSON.
     */
    public static void applyAlarmStatus(@NonNull DeviceState state,
                                        @Nullable JsonObject status) {
        if (status == null) return;
        state.alarmRinging = getBoolean(status, "alarmRinging");
        JsonObject ringing = getObject(status, "ringingAlarm");
        state.ringingAlarmId = (ringing != null) ? getLong(ringing, "id") : null;
        JsonObject next = getObject(status, "nextAlarm");
        state.nextAlarmId = (next != null) ? getLong(next, "id") : null;
        state.nextAlarm = (next != null) ? getString(next, "nextAlarm") : null;
    }

    @NonNull
    public static String formatUptime(long seconds) {
        long days = seconds / 86400;
        long hours = (seconds % 86400) / 3600;
        long minutes = (seconds % 3600) / 60;
        long secs = seconds % 60;
        return String.format(Locale.ROOT, "%dd %02d:%02d:%02d", days, hours, minutes, secs);
    }

    @NonNull
    public static String powerSource(int plugged) {
        if ((plugged & BatteryManager.BATTERY_PLUGGED_USB) != 0) return "usb";
        if ((plugged & BatteryManager.BATTERY_PLUGGED_AC) != 0) return "ac";
        if ((plugged & BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0) return "wireless";
        if ((plugged & BatteryManager.BATTERY_PLUGGED_DOCK) != 0) return "dock";
        return (plugged != 0) ? "other" : "none";
    }

    @NonNull
    public static String chargeStatus(int status) {
        switch (status) {
            case BatteryManager.BATTERY_STATUS_CHARGING:
                return "charging";
            case BatteryManager.BATTERY_STATUS_DISCHARGING:
                return "discharging";
            case BatteryManager.BATTERY_STATUS_FULL:
                return "full";
            case BatteryManager.BATTERY_STATUS_NOT_CHARGING:
                return "not_charging";
            default:
                return "unknown";
        }
    }

    @NonNull
    private String formatTimestamp(long millis) {
        return Instant.ofEpochMilli(millis)
                .atZone(zoneId)
                .toOffsetDateTime()
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    private static boolean getBoolean(JsonObject json, String key) {
        JsonElement value = json.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()
                && value.getAsBoolean();
    }

    @Nullable
    private static JsonObject getObject(JsonObject json, String key) {
        JsonElement value = json.get(key);
        return (value != null && value.isJsonObject()) ? value.getAsJsonObject() : null;
    }

    @Nullable
    private static Long getLong(JsonObject json, String key) {
        JsonElement value = json.get(key);
        if (value == null || !value.isJsonPrimitive()) return null;
        if (!value.getAsJsonPrimitive().isNumber()) return null;
        return value.getAsLong();
    }

    @Nullable
    private static String getString(JsonObject json, String key) {
        JsonElement value = json.get(key);
        if (value == null || value instanceof JsonNull || !value.isJsonPrimitive()) return null;
        return value.getAsString();
    }
}
