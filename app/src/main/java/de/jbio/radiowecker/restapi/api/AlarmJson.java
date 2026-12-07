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

package de.jbio.radiowecker.restapi.api;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

import de.jbio.radiowecker.alarmevents.AlarmEventFormatter;
import de.jbio.radiowecker.alarmevents.AlarmInfo;
import de.jbio.radiowecker.models.SimpleTime;
import de.jbio.radiowecker.radiostreamapi.models.FavoriteRadioStations;
import de.jbio.radiowecker.restapi.http.HttpException;
import de.jbio.radiowecker.restapi.http.HttpStatus;

/**
 * Converts alarms to the REST API JSON representation and validates incoming alarm JSON.
 * The output extends the alarm format of the webhooks ({@link AlarmEventFormatter}).
 */
public final class AlarmJson {

    /**
     * How a request body is interpreted.
     */
    public enum Mode {
        /** POST: hour and minute are required, missing fields get defaults. */
        CREATE,
        /** PUT: like CREATE, the alarm is replaced completely. */
        REPLACE,
        /** PATCH: only the given fields are changed. */
        PATCH
    }

    static final int MAX_NAME_LENGTH = 100;
    static final int MAX_SOUND_URI_LENGTH = 2048;
    private static final int MAX_DAYS = 14;
    private static final Set<String> SOUND_URI_SCHEMES = new HashSet<>(
            Arrays.asList("content", "android.resource", "file")
    );
    private static final Set<String> READ_ONLY_FIELDS = new HashSet<>(Arrays.asList(
            "id", "second", "recurring", "radioStationName", "autoSnoozeCount",
            "nextAlarm", "nextAlarmMillis"
    ));
    private static final String[] DAY_SHORT_NAMES = {"MO", "TU", "WE", "TH", "FR", "SA", "SU"};
    private static final String[] DAY_NAMES = {
            "MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY"
    };
    /** Bit flags of SimpleTime.recurringDays in the order Monday..Sunday. */
    private static final int[] DAY_FLAGS = {1 << 1, 1 << 2, 1 << 3, 1 << 4, 1 << 5, 1 << 6, 1};

    private final ZoneId zoneId;
    private final AlarmEventFormatter formatter;

    public AlarmJson(@NonNull ZoneId zoneId) {
        this.zoneId = zoneId;
        this.formatter = new AlarmEventFormatter(zoneId);
    }

    @NonNull
    public JsonObject toJson(@NonNull SimpleTime alarm, @Nullable String radioStationName,
                             long nowMillis) {
        AlarmInfo info = new AlarmInfo.Builder()
                .setId(alarm.id)
                .setName(alarm.name)
                .setTime(alarm.hour, alarm.min, alarm.second)
                .setRecurringDays(alarm.recurringDays)
                .setEnabled(alarm.isActive)
                .setVibrate(alarm.vibrate)
                .setRadioStation(alarm.radioStationIndex, radioStationName)
                .setAutoSnoozeCount(alarm.numAutoSnoozeCycles)
                .setNextAlarmMillis(nextAlarmMillis(alarm, nowMillis))
                .build();
        JsonObject json = formatter.toJson(info);
        if (!json.has("nextAlarm")) {
            json.add("nextAlarm", JsonNull.INSTANCE);
            json.add("nextAlarmMillis", JsonNull.INSTANCE);
        }
        json.addProperty("alarmSound", alarm.soundUri);
        Long notBefore = alarm.nextEventAfter;
        json.addProperty("notBefore",
                (notBefore != null && notBefore > nowMillis) ? formatTimestamp(notBefore) : null);
        return json;
    }

    /**
     * @return the next time the alarm rings, null if it is disabled.
     */
    @Nullable
    public Long nextAlarmMillis(@NonNull SimpleTime alarm, long nowMillis) {
        if (!alarm.isActive) return null;
        Calendar reference = Calendar.getInstance(TimeZone.getTimeZone(zoneId));
        reference.setTimeInMillis(nowMillis);
        Calendar next = alarm.getNextAlarmTime(reference);
        return (next != null) ? next.getTimeInMillis() : null;
    }

    @NonNull
    public String formatTimestamp(long millis) {
        return Instant.ofEpochMilli(millis)
                .atZone(zoneId)
                .toOffsetDateTime()
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    /**
     * Validates the request body and extracts the writable fields.
     *
     * @throws HttpException 400 with a descriptive message on invalid input.
     */
    @NonNull
    public AlarmPatch parse(@NonNull JsonObject json, @NonNull Mode mode) throws HttpException {
        AlarmPatch patch = new AlarmPatch();
        for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
            parseField(patch, entry.getKey(), entry.getValue());
        }
        if (mode != Mode.PATCH && (patch.hour == null || patch.minute == null)) {
            throw invalid("hour and minute (or time) are required");
        }
        return patch;
    }

    private void parseField(AlarmPatch patch, String key, JsonElement value)
            throws HttpException {
        switch (key) {
            case "name":
                patch.hasName = true;
                patch.name = parseName(value);
                break;
            case "hour":
                setHour(patch, parseInt(key, value, 0, 23));
                break;
            case "minute":
                setMinute(patch, parseInt(key, value, 0, 59));
                break;
            case "time":
                parseTime(patch, value);
                break;
            case "days":
                patch.recurringDays = parseDays(value);
                break;
            case "enabled":
                patch.enabled = parseBoolean(key, value);
                break;
            case "vibrate":
                patch.vibrate = parseBoolean(key, value);
                break;
            case "radioStationIndex":
                patch.radioStationIndex = value.isJsonNull()
                        ? -1
                        : parseInt(key, value, -1, FavoriteRadioStations.MAX_NUM_ENTRIES - 1);
                break;
            case "alarmSound":
                patch.hasSoundUri = true;
                patch.soundUri = parseSoundUri(value);
                break;
            case "notBefore":
                patch.hasNotBefore = true;
                patch.notBefore = parseNotBefore(value);
                break;
            default:
                if (!READ_ONLY_FIELDS.contains(key)) {
                    throw invalid("unknown field '" + abbreviate(key) + "'");
                }
        }
    }

    private static void setHour(AlarmPatch patch, int hour) throws HttpException {
        if (patch.hour != null && patch.hour != hour) {
            throw invalid("time and hour/minute contradict each other");
        }
        patch.hour = hour;
    }

    private static void setMinute(AlarmPatch patch, int minute) throws HttpException {
        if (patch.minute != null && patch.minute != minute) {
            throw invalid("time and hour/minute contradict each other");
        }
        patch.minute = minute;
    }

    private static void parseTime(AlarmPatch patch, JsonElement value) throws HttpException {
        String time = parseString("time", value);
        if (time == null || !time.matches("\\d{1,2}:\\d{2}")) {
            throw invalid("time must have the format HH:MM");
        }
        int colon = time.indexOf(':');
        int hour = Integer.parseInt(time.substring(0, colon));
        int minute = Integer.parseInt(time.substring(colon + 1));
        if (hour > 23 || minute > 59) {
            throw invalid("time must be between 00:00 and 23:59");
        }
        setHour(patch, hour);
        setMinute(patch, minute);
    }

    @Nullable
    private static String parseName(JsonElement value) throws HttpException {
        String name = parseString("name", value);
        if (name == null) return null;
        name = name.trim();
        if (name.length() > MAX_NAME_LENGTH) {
            throw invalid("name must not be longer than " + MAX_NAME_LENGTH + " characters");
        }
        return name;
    }

    static int parseDays(JsonElement value) throws HttpException {
        if (value.isJsonNull()) return 0;
        if (!value.isJsonArray()) {
            throw invalid("days must be an array of week days, e.g. [\"MO\", \"FR\"]");
        }
        JsonArray array = value.getAsJsonArray();
        if (array.size() > MAX_DAYS) {
            throw invalid("days contains too many entries");
        }
        int flags = 0;
        for (JsonElement day : array) {
            flags |= parseDay(day);
        }
        return flags;
    }

    private static int parseDay(JsonElement day) throws HttpException {
        if (day.isJsonPrimitive() && day.getAsJsonPrimitive().isString()) {
            String name = day.getAsString().trim().toUpperCase(Locale.ROOT);
            for (int i = 0; i < DAY_FLAGS.length; i++) {
                if (DAY_SHORT_NAMES[i].equals(name) || DAY_NAMES[i].equals(name)) {
                    return DAY_FLAGS[i];
                }
            }
        }
        throw invalid("days: invalid week day, use MO, TU, WE, TH, FR, SA or SU");
    }

    @Nullable
    static String parseSoundUri(JsonElement value) throws HttpException {
        String uri = parseString("alarmSound", value);
        if (uri == null || uri.isEmpty()) return null;
        if (uri.length() > MAX_SOUND_URI_LENGTH) {
            throw invalid("alarmSound is too long");
        }
        for (int i = 0; i < uri.length(); i++) {
            if (uri.charAt(i) <= 0x20 || uri.charAt(i) == 0x7f) {
                throw invalid("alarmSound must not contain whitespace or control characters");
            }
        }
        int colon = uri.indexOf(':');
        String scheme = (colon > 0) ? uri.substring(0, colon).toLowerCase(Locale.ROOT) : "";
        if (!SOUND_URI_SCHEMES.contains(scheme)) {
            throw invalid("alarmSound must be a content://, android.resource:// or file:// URI");
        }
        return uri;
    }

    @Nullable
    Long parseNotBefore(JsonElement value) throws HttpException {
        String text = parseString("notBefore", value);
        if (text == null || text.isEmpty()) return null;
        try {
            if (text.length() == 10) {
                return LocalDate.parse(text).atStartOfDay(zoneId).toInstant().toEpochMilli();
            }
            return OffsetDateTime.parse(text).toInstant().toEpochMilli();
        } catch (DateTimeParseException | ArithmeticException e) {
            throw invalid("notBefore must be a date (2026-12-24) or an ISO-8601 date-time "
                    + "with offset (2026-12-24T07:00:00+01:00)");
        }
    }

    private static int parseInt(String key, JsonElement value, int min, int max)
            throws HttpException {
        if (!isNumber(value)) {
            throw invalid(key + " must be an integer between " + min + " and " + max);
        }
        double number = value.getAsDouble();
        if (number != Math.rint(number) || number < min || number > max) {
            throw invalid(key + " must be an integer between " + min + " and " + max);
        }
        return (int) number;
    }

    private static boolean parseBoolean(String key, JsonElement value) throws HttpException {
        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()) {
            return value.getAsBoolean();
        }
        throw invalid(key + " must be true or false");
    }

    @Nullable
    private static String parseString(String key, JsonElement value) throws HttpException {
        if (value.isJsonNull()) return null;
        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            return value.getAsString();
        }
        throw invalid(key + " must be a string");
    }

    private static boolean isNumber(JsonElement value) {
        if (!value.isJsonPrimitive()) return false;
        JsonPrimitive primitive = value.getAsJsonPrimitive();
        return primitive.isNumber();
    }

    private static String abbreviate(String key) {
        return (key.length() > 40) ? key.substring(0, 40) + "..." : key;
    }

    private static HttpException invalid(String message) {
        return new HttpException(HttpStatus.BAD_REQUEST, message);
    }
}
