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

package de.jbio.radiowecker.ui;

/**
 * Color helpers of the alarm slider. Plain Java without Android dependencies so that it can
 * be unit tested.
 */
public final class AlarmSliderColors {

    private static final int SEARCH_STEPS = 12;

    private AlarmSliderColors() {
    }

    /** Relative luminance (WCAG) of an ARGB color in [0, 1], alpha is ignored. */
    public static double luminance(int color) {
        return 0.2126 * linear((color >> 16) & 0xFF)
                + 0.7152 * linear((color >> 8) & 0xFF)
                + 0.0722 * linear(color & 0xFF);
    }

    private static double linear(int channel) {
        double c = channel / 255.0;
        return (c <= 0.03928) ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /**
     * Mixes the color with as little white as needed to reach {@code minLuminance}. Colors
     * that are bright enough are returned unchanged, the alpha channel is kept.
     */
    public static int ensureMinLuminance(int color, double minLuminance) {
        if (luminance(color) >= minLuminance) return color;
        float low = 0.f;
        float high = 1.f;
        for (int i = 0; i < SEARCH_STEPS; i++) {
            float mid = (low + high) / 2.f;
            if (luminance(mixWithWhite(color, mid)) >= minLuminance) {
                high = mid;
            } else {
                low = mid;
            }
        }
        return mixWithWhite(color, high);
    }

    /** Linear mix of the color channels with white, {@code amount} in [0, 1]. */
    static int mixWithWhite(int color, float amount) {
        int r = mixChannel((color >> 16) & 0xFF, amount);
        int g = mixChannel((color >> 8) & 0xFF, amount);
        int b = mixChannel(color & 0xFF, amount);
        return (color & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    private static int mixChannel(int channel, float amount) {
        return Math.round(channel + (255 - channel) * amount);
    }

    /** Replaces the alpha channel of the color. */
    public static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }
}
