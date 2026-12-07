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

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
