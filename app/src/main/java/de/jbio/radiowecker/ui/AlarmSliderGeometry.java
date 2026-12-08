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
 * Geometry and threshold logic of the slider that stops or snoozes a ringing alarm.
 * <p>
 * All coordinates are view-local pixels. The handle rests in the middle of the track.
 * Horizontal: slide right to stop, left to snooze.
 * Vertical: slide up to stop, down to snooze.
 * <p>
 * The handle size can be limited, e.g. for a vertical track that is wider than the handle
 * needs to show upright labels. Handle travel, hints and icons then follow the handle size
 * ("core thickness") instead of the track thickness.
 * <p>
 * Plain Java without Android dependencies so that it can be unit tested.
 */
public final class AlarmSliderGeometry {

    public enum Orientation { HORIZONTAL, VERTICAL }

    public enum Action { NONE, STOP, SNOOZE }

    /**
     * Fraction of the possible handle travel that must be passed to trigger an action.
     * The former slider used half of the travel; slightly more avoids accidental triggers.
     */
    public static final float TRIGGER_FRACTION = 0.6f;

    /** Handle radius relative to half of the track thickness. */
    static final float HANDLE_SCALE = 0.9f;

    /** The handle can be grabbed well outside of its visible circle along the track. */
    static final float GRAB_FACTOR = 2.f;

    /** Maximum number of chevrons on each side of the handle. */
    static final int MAX_HINTS = 2;

    // sizes of the decorations relative to the track thickness
    private static final float HINT_SIZE = 0.12f;
    private static final float HINT_GAP = 0.15f;
    private static final float HINT_SPACING = 1.6f;
    private static final float ICON_SIZE = 0.45f;
    private static final float ICON_INSET = 0.25f;
    private static final float LABEL_INSET = 0.35f;
    private static final float CONTENT_GAP = 0.12f;
    /** Minimum distance of an upright label to the track outline, relative to the core. */
    private static final float UPRIGHT_LABEL_PADDING = 0.08f;
    /** Number of bisection steps to find the largest fitting text size. */
    private static final int TEXT_SIZE_STEPS = 16;

    private final Orientation orientation;
    private float width = 0.f;
    private float height = 0.f;
    private float maxHandleRadius = Float.MAX_VALUE;

    public AlarmSliderGeometry(@NonNull Orientation orientation) {
        this.orientation = orientation;
    }

    @NonNull
    public Orientation getOrientation() {
        return orientation;
    }

    public boolean isHorizontal() {
        return orientation == Orientation.HORIZONTAL;
    }

    public void setSize(float width, float height) {
        this.width = Math.max(0.f, width);
        this.height = Math.max(0.f, height);
    }

    /**
     * Limits the radius of the handle. A track thicker than the handle keeps the handle,
     * hints and icons at the size of a track of {@link #getCoreThickness()}.
     */
    public void setMaxHandleRadius(float radius) {
        this.maxHandleRadius = radius > 0.f ? radius : Float.MAX_VALUE;
    }

    /** Length of the track along the sliding axis. */
    public float getLength() {
        return isHorizontal() ? width : height;
    }

    /** Extent of the track perpendicular to the sliding axis. */
    public float getThickness() {
        return isHorizontal() ? height : width;
    }

    /**
     * Thickness of a track that exactly fits the handle; equals {@link #getThickness()}
     * unless the handle radius is limited.
     */
    public float getCoreThickness() {
        return Math.min(getThickness(), maxHandleRadius * 2.f / HANDLE_SCALE);
    }

    public float getHandleRadius() {
        float radius = Math.min(getThickness(), getLength()) / 2.f * HANDLE_SCALE;
        return Math.min(radius, maxHandleRadius);
    }

    /** Resting position of the handle center along the sliding axis. */
    public float getRestPosition() {
        return getLength() / 2.f;
    }

    /** Maximum distance the handle center can move from its resting position. */
    public float getTravel() {
        float edge = getCoreThickness() / 2.f;
        return Math.max(0.f, getRestPosition() - edge);
    }

    /** Distance from the resting position that triggers an action. */
    public float getTriggerDistance() {
        return getTravel() * TRIGGER_FRACTION;
    }

    /** Projects a touch point onto the sliding axis. */
    public float toAxis(float x, float y) {
        return isHorizontal() ? x : y;
    }

    /** True if a touch down at (x, y) grabs the handle. */
    public boolean isOnHandle(float x, float y) {
        if (getTravel() <= 0.f) return false;
        float cross = isHorizontal() ? y : x;
        if (cross < 0.f || cross > getThickness()) return false;
        float distance = Math.abs(toAxis(x, y) - getRestPosition());
        return distance <= getHandleRadius() * GRAB_FACTOR;
    }

    /**
     * Handle position for a drag that started at {@code downAxis} and is now at
     * {@code currentAxis}. Moving relative to the grab point avoids a jump of the handle.
     */
    public float positionForDrag(float downAxis, float currentAxis) {
        return clampPosition(getRestPosition() + currentAxis - downAxis);
    }

    public float clampPosition(float position) {
        float travel = getTravel();
        float rest = getRestPosition();
        return Math.max(rest - travel, Math.min(rest + travel, position));
    }

    /**
     * Signed progress of the handle in [-1, 1]: positive towards stop, negative towards
     * snooze, 0 at rest.
     */
    public float getProgress(float position) {
        float travel = getTravel();
        if (travel <= 0.f) return 0.f;
        float delta = clampPosition(position) - getRestPosition();
        if (!isHorizontal()) {
            // up (smaller y) means stop
            delta = -delta;
        }
        return Math.max(-1.f, Math.min(1.f, delta / travel));
    }

    /** Action to perform when the handle is released at {@code position}. */
    @NonNull
    public Action resolve(float position) {
        float progress = getProgress(position);
        if (progress >= TRIGGER_FRACTION) return Action.STOP;
        if (progress <= -TRIGGER_FRACTION) return Action.SNOOZE;
        return Action.NONE;
    }

    /** Position along the sliding axis at which the stop label/icon is centered. */
    public float getStopLabelPosition() {
        return getStopEndPosition(getThickness() / 2.f);
    }

    /** Position along the sliding axis at which the snooze label/icon is centered. */
    public float getSnoozeLabelPosition() {
        return getSnoozeEndPosition(getThickness() / 2.f);
    }

    /** Position along the sliding axis {@code offset} away from the stop end. */
    public float getStopEndPosition(float offset) {
        return isHorizontal() ? getLength() - offset : offset;
    }

    /** Position along the sliding axis {@code offset} away from the snooze end. */
    public float getSnoozeEndPosition(float offset) {
        return isHorizontal() ? offset : getLength() - offset;
    }

    /** Half of the extent of a direction hint (chevron). */
    public float getHintSize() {
        return getCoreThickness() * HINT_SIZE;
    }

    /** Distance of the center of the hint with {@code index} (0 = innermost) from rest. */
    public float getHintOffset(int index) {
        float size = getHintSize();
        float first = getHandleRadius() + getCoreThickness() * HINT_GAP + size / 2.f;
        return first + index * size * HINT_SPACING;
    }

    /** Distance from rest that is covered by the handle and {@code count} hints. */
    public float getHintExtent(int count) {
        if (count <= 0) return getHandleRadius();
        return getHintOffset(count - 1) + getHintSize() / 2.f;
    }

    public float getIconSize() {
        return getCoreThickness() * ICON_SIZE;
    }

    /** Distance of the icon center from its end of the track. */
    public float getIconOffset() {
        return getCoreThickness() * ICON_INSET + getIconSize() / 2.f;
    }

    /** Distance of the start of a label from its end of the track. */
    public float getLabelOffset(boolean withIcon) {
        if (!withIcon) return getCoreThickness() * LABEL_INSET;
        return getCoreThickness() * (ICON_INSET + CONTENT_GAP) + getIconSize();
    }

    /** Room for icon and label at each end if {@code hintCount} hints are shown. */
    float getEndSpace(int hintCount) {
        return getRestPosition() - getHintExtent(hintCount) - getCoreThickness() * CONTENT_GAP;
    }

    /**
     * Decides which decorations fit on the track. Priority: direction hints, labels, icons.
     *
     * @param labelWidthPerSize width of the widest label divided by its text size
     * @param maxTextSize       largest allowed text size
     * @param comfortableSize   smallest text size at which labels are shown next to icons
     * @param minTextSize       smallest text size at which labels are shown at all
     */
    @NonNull
    public Decorations layoutDecorations(float labelWidthPerSize, float maxTextSize,
                                         float comfortableSize, float minTextSize) {
        float comfortable = Math.min(comfortableSize, maxTextSize);
        float iconOffset = getIconOffset();
        for (int hints = MAX_HINTS; hints >= 1; hints--) {
            float space = getEndSpace(hints);
            float size = fitTextSize(space - getLabelOffset(true), labelWidthPerSize,
                    maxTextSize);
            if (size >= comfortable && size >= minTextSize) {
                return new Decorations(hints, true, size, iconOffset);
            }
            size = fitTextSize(space - getLabelOffset(false), labelWidthPerSize, maxTextSize);
            if (size >= minTextSize) {
                return new Decorations(hints, false, size, iconOffset);
            }
        }
        float iconEnd = getIconOffset() + getIconSize() / 2.f;
        for (int hints = MAX_HINTS; hints >= 1; hints--) {
            if (getEndSpace(hints) >= iconEnd) {
                return new Decorations(hints, true, 0.f, iconOffset);
            }
        }
        return new Decorations(0, true, 0.f, iconOffset);
    }

    /**
     * Layout of a vertical slider with upright (not rotated) labels. Seen from the stop end
     * (top): label, icon; seen from the snooze end (bottom): icon, label. Thus both labels
     * are above their icons. The labels are centered across the track and kept inside of
     * its rounded ends. Both labels get the same text size.
     * Priority: direction hints, comfortable text size, smaller text.
     *
     * @param stopWidthPerSize   width of the stop label divided by its text size
     * @param snoozeWidthPerSize width of the snooze label divided by its text size
     * @param labelHeightPerSize height of a text line divided by its text size
     * @return the decorations or null if the track is horizontal or the labels do not fit
     * at {@code minTextSize}
     */
    @Nullable
    public Decorations layoutUprightDecorations(float stopWidthPerSize,
                                                float snoozeWidthPerSize,
                                                float labelHeightPerSize, float maxTextSize,
                                                float comfortableSize, float minTextSize) {
        if (isHorizontal() || maxTextSize <= 0.f || minTextSize <= 0.f) return null;
        UprightLabels labels = new UprightLabels(stopWidthPerSize, snoozeWidthPerSize,
                labelHeightPerSize);
        float comfortable = Math.max(minTextSize, Math.min(comfortableSize, maxTextSize));
        for (float lowest : new float[]{comfortable, minTextSize}) {
            for (int hints = MAX_HINTS; hints >= 1; hints--) {
                Decorations d = layoutUpright(hints, labels, lowest, maxTextSize);
                if (d != null) return d;
            }
        }
        return null;
    }

    @Nullable
    private Decorations layoutUpright(int hints, UprightLabels labels, float minSize,
                                      float maxSize) {
        if (minSize > maxSize) return null;
        float space = getEndSpace(hints);
        if (!fitsUpright(space, labels, minSize)) return null;
        float low = minSize;
        float high = maxSize;
        if (fitsUpright(space, labels, high)) {
            low = high;
        }
        for (int i = 0; i < TEXT_SIZE_STEPS && high - low > 0.01f; i++) {
            float mid = (low + high) / 2.f;
            if (fitsUpright(space, labels, mid)) {
                low = mid;
            } else {
                high = mid;
            }
        }
        return uprightDecorations(hints, labels, low);
    }

    private boolean fitsUpright(float space, UprightLabels labels, float size) {
        float labelHeight = labels.heightPerSize * size;
        float stopLabelStart = getUprightLabelStart(labels.stopWidthPerSize * size, 0.f);
        float snoozeLabelStart = getUprightLabelStart(labels.snoozeWidthPerSize * size,
                getSnoozeLabelMinStart());
        if (Float.isInfinite(stopLabelStart) || Float.isInfinite(snoozeLabelStart)) {
            return false;
        }
        float stopEnd = stopLabelStart + labelHeight + getContentGap() + getIconSize();
        float snoozeEnd = snoozeLabelStart + labelHeight;
        return stopEnd <= space && snoozeEnd <= space;
    }

    private Decorations uprightDecorations(int hints, UprightLabels labels, float size) {
        float labelHeight = labels.heightPerSize * size;
        float stopLabelStart = getUprightLabelStart(labels.stopWidthPerSize * size, 0.f);
        float stopLabel = stopLabelStart + labelHeight / 2.f;
        float stopIcon = stopLabelStart + labelHeight + getContentGap() + getIconSize() / 2.f;
        float snoozeLabel = getUprightLabelStart(labels.snoozeWidthPerSize * size,
                getSnoozeLabelMinStart()) + labelHeight / 2.f;
        return new Decorations(hints, true, size, true, stopLabel, snoozeLabel,
                stopIcon, getIconOffset());
    }

    /** Text metrics of the labels relative to their text size. */
    private static final class UprightLabels {
        final float stopWidthPerSize;
        final float snoozeWidthPerSize;
        final float heightPerSize;

        UprightLabels(float stopWidthPerSize, float snoozeWidthPerSize, float heightPerSize) {
            this.stopWidthPerSize = stopWidthPerSize;
            this.snoozeWidthPerSize = snoozeWidthPerSize;
            this.heightPerSize = heightPerSize;
        }
    }

    private float getContentGap() {
        return getCoreThickness() * CONTENT_GAP;
    }

    /** The snooze label starts after the icon at the snooze end. */
    private float getSnoozeLabelMinStart() {
        return getIconOffset() + getIconSize() / 2.f + getContentGap();
    }

    /**
     * Smallest distance from the end of the track at which an upright label of the given
     * width starts without touching the rounded end, at least {@code minStart}.
     * Infinite if the label is too wide for the track.
     */
    float getUprightLabelStart(float labelWidth, float minStart) {
        float radius = getThickness() / 2.f;
        float half = labelWidth / 2.f + getCoreThickness() * UPRIGHT_LABEL_PADDING;
        if (half >= radius) return Float.POSITIVE_INFINITY;
        float cap = radius - (float) Math.sqrt(radius * radius - half * half);
        float inset = getCoreThickness() * CONTENT_GAP;
        return Math.max(minStart, Math.max(inset, cap));
    }

    private static float fitTextSize(float available, float widthPerSize, float maxSize) {
        if (available <= 0.f || maxSize <= 0.f) return 0.f;
        if (widthPerSize <= 0.f) return maxSize;
        return Math.min(maxSize, available / widthPerSize);
    }

    /**
     * Result of {@link #layoutDecorations} and {@link #layoutUprightDecorations}.
     * Offsets are distances of the centers from the respective end of the track.
     */
    public static final class Decorations {
        /** Number of chevrons on each side of the handle. */
        public final int hintCount;
        public final boolean showIcons;
        /** Text size of the labels, 0 if the labels are hidden. */
        public final float textSize;
        /** Labels are drawn upright across a vertical track instead of along the track. */
        public final boolean upright;
        /** Center of the upright stop label, 0 if the labels run along the track. */
        public final float stopLabelOffset;
        /** Center of the upright snooze label, 0 if the labels run along the track. */
        public final float snoozeLabelOffset;
        public final float stopIconOffset;
        public final float snoozeIconOffset;

        Decorations(int hintCount, boolean showIcons, float textSize, float iconOffset) {
            this(hintCount, showIcons, textSize, false, 0.f, 0.f, iconOffset, iconOffset);
        }

        Decorations(int hintCount, boolean showIcons, float textSize, boolean upright,
                    float stopLabelOffset, float snoozeLabelOffset,
                    float stopIconOffset, float snoozeIconOffset) {
            this.hintCount = hintCount;
            this.showIcons = showIcons;
            this.textSize = textSize;
            this.upright = upright;
            this.stopLabelOffset = stopLabelOffset;
            this.snoozeLabelOffset = snoozeLabelOffset;
            this.stopIconOffset = stopIconOffset;
            this.snoozeIconOffset = snoozeIconOffset;
        }
    }
}
