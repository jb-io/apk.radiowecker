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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Computes where the alarm slider is placed on screen. Plain Java for unit tests.
 */
public final class AlarmSliderPlacement {

    /** The vertical slider spans at least this fraction of the window height. */
    public static final float VERTICAL_MIN_FRACTION = 0.6f;
    /** The other vertical layout is only used if it allows a clock this much larger. */
    static final float LAYOUT_SWITCH_FACTOR = 1.1f;

    private AlarmSliderPlacement() {
    }

    /** Immutable rectangle in pixels. */
    public static final class Box {
        public final int left;
        public final int top;
        public final int right;
        public final int bottom;

        public Box(int left, int top, int right, int bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        public int width() {
            return right - left;
        }

        public int height() {
            return bottom - top;
        }

        public boolean intersects(@NonNull Box other) {
            return left < other.right && other.left < right
                    && top < other.bottom && other.top < bottom;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Box)) return false;
            Box box = (Box) o;
            return left == box.left && top == box.top
                    && right == box.right && bottom == box.bottom;
        }

        @Override
        public int hashCode() {
            int result = left;
            result = 31 * result + top;
            result = 31 * result + right;
            result = 31 * result + bottom;
            return result;
        }

        @NonNull
        @Override
        public String toString() {
            return "Box(" + left + ", " + top + ", " + right + ", " + bottom + ")";
        }
    }

    /** Size parameters of the slider in pixels. */
    public static final class Dimensions {
        final int thickness;
        final int minLength;
        final int maxLength;
        final int margin;
        /** Minimum distance of the horizontal slider to the bottom of the band. */
        final int bottomGap;
        /** The clock area next to a vertical slider must be at least this wide and high. */
        final int minClockSize;

        public Dimensions(int thickness, int minLength, int maxLength, int margin) {
            this(thickness, minLength, maxLength, margin, margin, 0);
        }

        public Dimensions(int thickness, int minLength, int maxLength, int margin,
                          int bottomGap, int minClockSize) {
            this.thickness = thickness;
            this.minLength = minLength;
            this.maxLength = maxLength;
            this.margin = margin;
            this.bottomGap = bottomGap;
            this.minClockSize = minClockSize;
        }
    }

    /** Result of {@link #vertical}: bounds of the slider and the area left for the clock. */
    public static final class VerticalLayout {
        @NonNull
        public final Box slider;
        @NonNull
        public final Box clockArea;
        /** True if the clock is above the slider, false if it is beside it. */
        public final boolean above;

        VerticalLayout(@NonNull Box slider, @NonNull Box clockArea, boolean above) {
            this.slider = slider;
            this.clockArea = clockArea;
            this.above = above;
        }
    }

    /**
     * Horizontal slider: centered horizontally on the band of the bottom panel. It keeps at
     * least {@code bottomGap} to the bottom of the band and the margin to {@code bottomLimit}.
     * If the slider is thicker than the band, it grows upwards.
     *
     * @param containerWidth width of the screen area
     * @param bandTop        top of the bottom panel
     * @param bandHeight     height of the bottom panel without system insets
     * @param bottomLimit    lowest usable position, e.g. the top of the system gesture area
     * @param sideInset      horizontal safe inset (display cutouts)
     */
    @NonNull
    public static Box horizontal(int containerWidth, int bandTop, int bandHeight,
                                 int bottomLimit, int sideInset,
                                 @NonNull Dimensions dimensions) {
        int edge = sideInset + dimensions.margin;
        int length = Math.min(dimensions.maxLength, containerWidth - 2 * edge);
        length = Math.max(0, length);
        int left = (containerWidth - length) / 2;
        int gap = Math.max(dimensions.bottomGap, (bandHeight - dimensions.thickness) / 2);
        int bottom = Math.min(bandTop + bandHeight - gap, bottomLimit - dimensions.margin);
        int top = bottom - dimensions.thickness;
        return new Box(left, top, left + length, bottom);
    }

    /**
     * Area of the content that is not covered by a horizontal slider (plus margin), or null
     * if the slider does not reach into the content area.
     */
    @Nullable
    public static Box clockAreaAbove(@NonNull Box content, @NonNull Box slider, int margin) {
        int bottom = slider.top - margin;
        if (bottom >= content.bottom) return null;
        return new Box(content.left, content.top, content.right, Math.max(content.top, bottom));
    }

    /**
     * Length of the vertical slider: at least {@link #VERTICAL_MIN_FRACTION} of the
     * reference (window) height and not below the minimum length.
     */
    public static int verticalLength(int referenceHeight, @NonNull Dimensions dimensions) {
        int length = (int) Math.ceil(referenceHeight * VERTICAL_MIN_FRACTION);
        return Math.max(dimensions.minLength, length);
    }

    /**
     * Vertical slider. The clock is moved out of its way, two layouts are possible:
     * <ul>
     * <li>above: the slider sits horizontally centered at the bottom of the content area,
     * the clock uses the full width above it (typical for portrait),</li>
     * <li>beside: the slider is vertically centered at the end (right) side, the clock uses
     * the full height left of it (typical for landscape). If the content area is too low,
     * the slider may reach into the top and bottom panel, but stays inside the safe area.</li>
     * </ul>
     * The layout that allows the larger clock is used. To avoid jumping between both layouts,
     * e.g. if the size of the clock changes slightly, the previous layout is kept unless the
     * other one allows a clock at least {@link #LAYOUT_SWITCH_FACTOR} times larger.
     *
     * @param content         content area (between top and bottom panel)
     * @param safe            area without system bars, gesture areas and cutouts
     * @param sideInset       horizontal safe inset (display cutouts)
     * @param referenceHeight height of the window, the slider spans at least 60% of it
     * @param clockWidth      unscaled width of the clock, 0 if unknown
     * @param clockHeight     unscaled height of the clock, 0 if unknown
     * @param previous        layout used before, null if none
     * @return the layout or null if there is no room for a vertical slider
     */
    @Nullable
    public static VerticalLayout vertical(@NonNull Box content, @NonNull Box safe,
                                          int sideInset, int referenceHeight,
                                          int clockWidth, int clockHeight,
                                          @Nullable VerticalLayout previous,
                                          @NonNull Dimensions dimensions) {
        int margin = dimensions.margin;
        int right = Math.min(content.right - sideInset, safe.right) - margin;
        int left = right - dimensions.thickness;
        if (left < Math.max(content.left, safe.left) + margin) return null;
        int length = verticalLength(referenceHeight, dimensions);

        int minLeft = Math.max(content.left + sideInset, safe.left) + margin;
        int centeredLeft = Math.min(left, minLeft + (right - minLeft - dimensions.thickness) / 2);
        VerticalLayout above = above(content, safe, centeredLeft,
                centeredLeft + dimensions.thickness, length, dimensions);
        VerticalLayout beside = beside(content, safe, left, right, length, dimensions);
        if (above == null) return beside;
        if (beside == null) return above;
        if (clockWidth <= 0 || clockHeight <= 0) {
            return content.height() > content.width() ? above : beside;
        }
        float fitAbove = fitScale(above.clockArea, clockWidth, clockHeight);
        float fitBeside = fitScale(beside.clockArea, clockWidth, clockHeight);
        if (previous != null) {
            if (previous.above) {
                fitAbove *= LAYOUT_SWITCH_FACTOR;
            } else {
                fitBeside *= LAYOUT_SWITCH_FACTOR;
            }
        }
        return fitAbove >= fitBeside ? above : beside;
    }

    @Nullable
    private static VerticalLayout above(Box content, Box safe, int left, int right,
                                        int length, Dimensions dimensions) {
        int bottom = Math.min(content.bottom, safe.bottom) - dimensions.margin;
        int top = bottom - length;
        Box clockArea = new Box(content.left, content.top, content.right,
                top - dimensions.margin);
        if (!isUsableClockArea(clockArea, dimensions)) return null;
        return new VerticalLayout(new Box(left, top, right, bottom), clockArea, true);
    }

    @Nullable
    private static VerticalLayout beside(Box content, Box safe, int left, int right,
                                         int length, Dimensions dimensions) {
        int minTop = safe.top + dimensions.margin;
        int maxBottom = safe.bottom - dimensions.margin;
        if (maxBottom - minTop < length) return null;
        int top = content.top + (content.height() - length) / 2;
        top = Math.max(minTop, Math.min(maxBottom - length, top));
        Box clockArea = new Box(content.left, content.top, left - dimensions.margin,
                content.bottom);
        if (!isUsableClockArea(clockArea, dimensions)) return null;
        return new VerticalLayout(new Box(left, top, right, top + length), clockArea, false);
    }

    private static boolean isUsableClockArea(Box area, Dimensions dimensions) {
        int min = Math.max(1, dimensions.minClockSize);
        return area.width() >= min && area.height() >= min;
    }

    /**
     * Largest scale factor at which a clock of the given unscaled size fits into the area.
     * Returns {@link Float#MAX_VALUE} if the size of the clock is unknown.
     */
    public static float fitScale(@NonNull Box area, int clockWidth, int clockHeight) {
        if (clockWidth <= 0 || clockHeight <= 0) return Float.MAX_VALUE;
        float scaleX = Math.max(0, area.width()) / (float) clockWidth;
        float scaleY = Math.max(0, area.height()) / (float) clockHeight;
        return Math.min(scaleX, scaleY);
    }
}
