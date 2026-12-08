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

package de.jbio.radiowecker.repositories;

/**
 * Plain Java helpers for the flashlight auto-off timer and torch dimming.
 */
public final class FlashlightTimer {

    public static final int MIN_DURATION_MINUTES = 1;
    public static final int MAX_DURATION_MINUTES = 60;
    public static final int DEFAULT_SHORT_DURATION_MINUTES = 1;
    public static final int DEFAULT_LONG_DURATION_MINUTES = 5;
    public static final int MIN_BRIGHTNESS_PERCENT = 1;
    public static final int MAX_BRIGHTNESS_PERCENT = 100;
    public static final int DEFAULT_BRIGHTNESS_PERCENT = 100;
    /** Marks that no auto-off timer is running. */
    public static final long NO_TIMER = 0L;

    private static final long MILLIS_PER_MINUTE = 60_000L;
    private static final long MILLIS_PER_SECOND = 1_000L;
    private static final long SECONDS_PER_MINUTE = 60L;
    private static final long SECONDS_PER_HOUR = 3_600L;

    private FlashlightTimer() {
    }

    public static int clampDurationMinutes(int minutes) {
        return clamp(minutes, MIN_DURATION_MINUTES, MAX_DURATION_MINUTES);
    }

    public static int clampBrightnessPercent(int percent) {
        return clamp(percent, MIN_BRIGHTNESS_PERCENT, MAX_BRIGHTNESS_PERCENT);
    }

    /**
     * A torch is dimmable if it supports more than one strength level
     * (CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL).
     */
    public static boolean isDimmable(int maxStrengthLevel) {
        return maxStrengthLevel > 1;
    }

    /**
     * Maps a brightness percentage to a torch strength level in the range 1..maxStrengthLevel.
     * Returns 1 for non-dimmable torches.
     */
    public static int toStrengthLevel(int percent, int maxStrengthLevel) {
        if (!isDimmable(maxStrengthLevel)) return 1;
        int clamped = clampBrightnessPercent(percent);
        int level = Math.round(clamped * maxStrengthLevel / (float) MAX_BRIGHTNESS_PERCENT);
        return clamp(level, 1, maxStrengthLevel);
    }

    public static long offAtMillis(long nowMillis, int durationMinutes) {
        return nowMillis + clampDurationMinutes(durationMinutes) * MILLIS_PER_MINUTE;
    }

    public static boolean isTimerRunning(long offAtMillis, long nowMillis) {
        return offAtMillis != NO_TIMER && offAtMillis > nowMillis;
    }

    /**
     * Remaining minutes until the torch turns off, rounded up so that "1 min" is shown until
     * the very end. Returns 0 if no timer is running.
     */
    public static int remainingMinutes(long offAtMillis, long nowMillis) {
        if (!isTimerRunning(offAtMillis, nowMillis)) return 0;
        long remaining = offAtMillis - nowMillis;
        return (int) ((remaining + MILLIS_PER_MINUTE - 1) / MILLIS_PER_MINUTE);
    }

    /**
     * Remaining seconds until the torch turns off, rounded up so that "0:01" is shown until
     * the very end. Returns 0 if no timer is running.
     */
    public static long remainingSeconds(long offAtMillis, long nowMillis) {
        if (!isTimerRunning(offAtMillis, nowMillis)) return 0;
        long remaining = offAtMillis - nowMillis;
        return (remaining + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND;
    }

    /**
     * Remaining time formatted as m:ss, or h:mm:ss if at least one hour is left. Returns an
     * empty string if no timer is running.
     */
    public static String formatRemaining(long offAtMillis, long nowMillis) {
        long seconds = remainingSeconds(offAtMillis, nowMillis);
        if (seconds <= 0) return "";
        return formatSeconds(seconds);
    }

    /**
     * Formats a duration as m:ss, or h:mm:ss if it is at least one hour. Always uses ASCII
     * digits. Negative values are treated as 0.
     */
    public static String formatSeconds(long totalSeconds) {
        long value = Math.max(0, totalSeconds);
        long hours = value / SECONDS_PER_HOUR;
        long minutes = (value % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE;
        long seconds = value % SECONDS_PER_MINUTE;
        StringBuilder builder = new StringBuilder();
        if (hours > 0) {
            builder.append(hours).append(':');
            appendTwoDigits(builder, minutes);
        } else {
            builder.append(minutes);
        }
        builder.append(':');
        appendTwoDigits(builder, seconds);
        return builder.toString();
    }

    /**
     * Delay until the formatted remaining time changes next, i.e. until the next full second of
     * the remaining time is reached. Returns 0 if no timer is running.
     */
    public static long millisUntilNextTick(long offAtMillis, long nowMillis) {
        if (!isTimerRunning(offAtMillis, nowMillis)) return 0;
        long rest = (offAtMillis - nowMillis) % MILLIS_PER_SECOND;
        return rest == 0 ? MILLIS_PER_SECOND : rest;
    }

    private static void appendTwoDigits(StringBuilder builder, long value) {
        if (value < 10) {
            builder.append('0');
        }
        builder.append(value);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
