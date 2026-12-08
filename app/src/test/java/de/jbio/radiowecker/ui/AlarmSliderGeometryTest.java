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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import de.jbio.radiowecker.ui.AlarmSliderGeometry.Action;
import de.jbio.radiowecker.ui.AlarmSliderGeometry.Decorations;
import de.jbio.radiowecker.ui.AlarmSliderGeometry.Orientation;

public class AlarmSliderGeometryTest {
    private static final float DELTA = 0.001f;

    private static AlarmSliderGeometry horizontal() {
        AlarmSliderGeometry geometry = new AlarmSliderGeometry(Orientation.HORIZONTAL);
        geometry.setSize(500f, 100f);
        return geometry;
    }

    private static AlarmSliderGeometry vertical() {
        AlarmSliderGeometry geometry = new AlarmSliderGeometry(Orientation.VERTICAL);
        geometry.setSize(100f, 500f);
        return geometry;
    }

    @Test
    public void dimensionsFollowOrientation() {
        AlarmSliderGeometry h = horizontal();
        assertEquals(500f, h.getLength(), DELTA);
        assertEquals(100f, h.getThickness(), DELTA);
        AlarmSliderGeometry v = vertical();
        assertEquals(500f, v.getLength(), DELTA);
        assertEquals(100f, v.getThickness(), DELTA);
        assertEquals(250f, v.getRestPosition(), DELTA);
        // handle center stops half a thickness before each end
        assertEquals(200f, v.getTravel(), DELTA);
        assertEquals(45f, v.getHandleRadius(), DELTA);
    }

    @Test
    public void horizontalRightIsStopLeftIsSnooze() {
        AlarmSliderGeometry g = horizontal();
        assertEquals(Action.STOP, g.resolve(g.getRestPosition() + g.getTravel()));
        assertEquals(Action.SNOOZE, g.resolve(g.getRestPosition() - g.getTravel()));
    }

    @Test
    public void verticalUpIsStopDownIsSnooze() {
        AlarmSliderGeometry g = vertical();
        assertEquals(Action.STOP, g.resolve(g.getRestPosition() - g.getTravel()));
        assertEquals(Action.SNOOZE, g.resolve(g.getRestPosition() + g.getTravel()));
        assertTrue(g.getStopLabelPosition() < g.getSnoozeLabelPosition());
    }

    @Test
    public void thresholdIsRelativeToTravel() {
        for (AlarmSliderGeometry g : new AlarmSliderGeometry[]{horizontal(), vertical()}) {
            float rest = g.getRestPosition();
            float trigger = g.getTriggerDistance();
            assertEquals(120f, trigger, DELTA);
            assertEquals(Action.NONE, g.resolve(rest + trigger - 1f));
            assertEquals(Action.NONE, g.resolve(rest - trigger + 1f));
            assertTrue(g.resolve(rest + trigger) != Action.NONE);
            assertTrue(g.resolve(rest - trigger) != Action.NONE);
        }
    }

    @Test
    public void thresholdScalesWithTrackLength() {
        AlarmSliderGeometry g = new AlarmSliderGeometry(Orientation.HORIZONTAL);
        g.setSize(1000f, 100f);
        assertEquals(450f * AlarmSliderGeometry.TRIGGER_FRACTION, g.getTriggerDistance(), DELTA);
        assertEquals(Action.NONE, g.resolve(g.getRestPosition() + 200f));
    }

    @Test
    public void smallMovementsDoNotTrigger() {
        AlarmSliderGeometry g = horizontal();
        float rest = g.getRestPosition();
        assertEquals(Action.NONE, g.resolve(rest));
        assertEquals(Action.NONE, g.resolve(rest + 20f));
        assertEquals(Action.NONE, g.resolve(rest - 20f));
    }

    @Test
    public void handleCanOnlyBeGrabbedNearItsCenter() {
        AlarmSliderGeometry g = horizontal();
        assertTrue(g.isOnHandle(250f, 50f));
        assertTrue(g.isOnHandle(250f + 45f * AlarmSliderGeometry.GRAB_FACTOR, 50f));
        assertFalse(g.isOnHandle(250f + 45f * AlarmSliderGeometry.GRAB_FACTOR + 1f, 50f));
        // touching the labels at the ends must not start a slide
        assertFalse(g.isOnHandle(20f, 50f));
        assertFalse(g.isOnHandle(480f, 50f));
        // outside of the track
        assertFalse(g.isOnHandle(250f, -1f));
        assertFalse(g.isOnHandle(250f, 101f));

        AlarmSliderGeometry v = vertical();
        assertTrue(v.isOnHandle(50f, 250f));
        assertFalse(v.isOnHandle(50f, 20f));
        assertFalse(v.isOnHandle(101f, 250f));
    }

    @Test
    public void dragIsRelativeToGrabPointAndClamped() {
        AlarmSliderGeometry g = horizontal();
        float rest = g.getRestPosition();
        // grabbing off-center does not make the handle jump
        assertEquals(rest, g.positionForDrag(270f, 270f), DELTA);
        assertEquals(rest + 30f, g.positionForDrag(270f, 300f), DELTA);
        assertEquals(rest + g.getTravel(), g.positionForDrag(250f, 5000f), DELTA);
        assertEquals(rest - g.getTravel(), g.positionForDrag(250f, -5000f), DELTA);
    }

    @Test
    public void progressIsSignedAndBounded() {
        AlarmSliderGeometry v = vertical();
        float rest = v.getRestPosition();
        assertEquals(0f, v.getProgress(rest), DELTA);
        assertEquals(1f, v.getProgress(-1000f), DELTA);
        assertEquals(-1f, v.getProgress(1000f), DELTA);
        assertEquals(0.5f, v.getProgress(rest - 100f), DELTA);
    }

    @Test
    public void degenerateSizesNeverTrigger() {
        AlarmSliderGeometry g = new AlarmSliderGeometry(Orientation.HORIZONTAL);
        assertEquals(Action.NONE, g.resolve(100f));
        assertFalse(g.isOnHandle(0f, 0f));
        g.setSize(80f, 100f);
        assertEquals(0f, g.getTravel(), DELTA);
        assertEquals(Action.NONE, g.resolve(1000f));
        assertFalse(g.isOnHandle(40f, 50f));
    }

    private static AlarmSliderGeometry sized(Orientation orientation, float length) {
        AlarmSliderGeometry g = new AlarmSliderGeometry(orientation);
        if (orientation == Orientation.HORIZONTAL) {
            g.setSize(length, 64f);
        } else {
            g.setSize(64f, length);
        }
        return g;
    }

    @Test
    public void shortLabelsAreShownWithIconsAndHints() {
        // phone in portrait, "Snooze"
        Decorations d = sized(Orientation.HORIZONTAL, 344f)
                .layoutDecorations(3.1f, 20f, 14f, 11f);
        assertEquals(2, d.hintCount);
        assertTrue(d.showIcons);
        assertTrue(d.textSize >= 14f);
    }

    @Test
    public void longLabelsKeepHintsAndDropIcons() {
        // phone in portrait, "Schlummern"
        Decorations d = sized(Orientation.HORIZONTAL, 344f)
                .layoutDecorations(5.6f, 20f, 14f, 11f);
        assertEquals(2, d.hintCount);
        assertFalse(d.showIcons);
        assertTrue(d.textSize >= 11f);
    }

    @Test
    public void verticalLabelsAreShownForLongWords() {
        // vertical slider in portrait next to the clock, labels run along the track
        Decorations d = sized(Orientation.VERTICAL, 290f)
                .layoutDecorations(5.6f, 20f, 14f, 11f);
        assertTrue(d.hintCount > 0);
        assertTrue(d.textSize >= 11f);
    }

    @Test
    public void shortTrackFallsBackToIcons() {
        Decorations d = sized(Orientation.VERTICAL, 176f)
                .layoutDecorations(5.6f, 20f, 14f, 11f);
        assertTrue(d.showIcons);
        assertEquals(0f, d.textSize, DELTA);
    }

    @Test
    public void decorationsNeverOverlap() {
        for (Orientation orientation : Orientation.values()) {
            for (float length = 120f; length <= 800f; length += 8f) {
                for (float widthPerSize = 1f; widthPerSize <= 8f; widthPerSize += 0.5f) {
                    assertNoOverlap(sized(orientation, length), widthPerSize);
                }
            }
        }
    }

    private static void assertNoOverlap(AlarmSliderGeometry g, float widthPerSize) {
        Decorations d = g.layoutDecorations(widthPerSize, 20f, 14f, 11f);
        float limit = g.getRestPosition() - g.getHintExtent(d.hintCount) + DELTA;
        if (d.textSize > 0f) {
            assertTrue(d.textSize >= 11f && d.textSize <= 20f);
            float labelEnd = g.getLabelOffset(d.showIcons) + widthPerSize * d.textSize;
            assertTrue(labelEnd <= limit);
        }
        if (d.showIcons && d.hintCount > 0) {
            assertTrue(g.getIconOffset() + g.getIconSize() / 2f <= limit);
        }
    }

    @Test
    public void endPositionsFollowOrientation() {
        AlarmSliderGeometry h = horizontal();
        assertEquals(490f, h.getStopEndPosition(10f), DELTA);
        assertEquals(10f, h.getSnoozeEndPosition(10f), DELTA);
        AlarmSliderGeometry v = vertical();
        assertEquals(10f, v.getStopEndPosition(10f), DELTA);
        assertEquals(490f, v.getSnoozeEndPosition(10f), DELTA);
    }

    @Test
    public void hintsAreOutsideOfTheHandle() {
        AlarmSliderGeometry g = horizontal();
        float innerEdge = g.getHintOffset(0) - g.getHintSize() / 2f;
        assertTrue(innerEdge > g.getHandleRadius());
        assertTrue(g.getHintOffset(1) > g.getHintOffset(0));
        assertEquals(g.getHandleRadius(), g.getHintExtent(0), DELTA);
    }

    /** Vertical slider of a phone in portrait: wider track, handle as large as before. */
    private static AlarmSliderGeometry wide(float thickness, float length) {
        AlarmSliderGeometry g = new AlarmSliderGeometry(Orientation.VERTICAL);
        g.setMaxHandleRadius(38.5f);
        g.setSize(thickness, length);
        return g;
    }

    @Test
    public void limitedHandleKeepsItsSizeOnWideTracks() {
        AlarmSliderGeometry g = wide(120f, 549f);
        assertEquals(38.5f, g.getHandleRadius(), DELTA);
        assertEquals(38.5f * 2f / AlarmSliderGeometry.HANDLE_SCALE, g.getCoreThickness(),
                DELTA);
        // the handle travels as close to the ends as on a track that fits the handle
        assertEquals(274.5f - g.getCoreThickness() / 2f, g.getTravel(), DELTA);
        // hints and icons keep their size
        AlarmSliderGeometry narrow = new AlarmSliderGeometry(Orientation.VERTICAL);
        narrow.setSize(g.getCoreThickness(), 549f);
        assertEquals(narrow.getIconSize(), g.getIconSize(), DELTA);
        assertEquals(narrow.getHintOffset(1), g.getHintOffset(1), DELTA);
        // without a limit nothing changes
        assertEquals(100f, vertical().getCoreThickness(), DELTA);
        assertEquals(100f, horizontal().getCoreThickness(), DELTA);
    }

    @Test
    public void uprightLabelsAreAboveTheirIcons() {
        // phone in portrait, "Schlummern"
        AlarmSliderGeometry g = wide(120f, 549f);
        Decorations d = g.layoutUprightDecorations(3.9f, 5.3f, 1.17f, 20f, 14f, 11f);
        assertNotNull(d);
        assertTrue(d.upright);
        assertTrue(d.showIcons);
        assertEquals(2, d.hintCount);
        assertTrue(d.textSize >= 14f && d.textSize <= 20f);
        // stop end (top): label at the end, icon towards the center
        assertTrue(d.stopLabelOffset < d.stopIconOffset);
        // snooze end (bottom): icon at the end, label towards the center
        assertTrue(d.snoozeIconOffset < d.snoozeLabelOffset);
        // in view coordinates both labels are above their icons
        assertTrue(g.getStopEndPosition(d.stopLabelOffset)
                < g.getStopEndPosition(d.stopIconOffset));
        assertTrue(g.getSnoozeEndPosition(d.snoozeLabelOffset)
                < g.getSnoozeEndPosition(d.snoozeIconOffset));
        assertUprightValid(g, d, 3.9f, 5.3f, 1.17f);
        // the shorter stop label is closer to the end than the snooze label
        assertTrue(d.stopLabelOffset < d.snoozeLabelOffset);
    }

    @Test
    public void uprightLabelsShrinkToFitTheWidth() {
        AlarmSliderGeometry g = wide(120f, 549f);
        Decorations d = g.layoutUprightDecorations(8f, 8f, 1.17f, 20f, 14f, 11f);
        assertNotNull(d);
        assertTrue(d.textSize < 14f && d.textSize >= 11f);
        assertUprightValid(g, d, 8f, 8f, 1.17f);
    }

    @Test
    public void uprightLabelsFallBackIfTooLong() {
        // very long translation: does not fit at the minimum text size
        assertNull(wide(120f, 549f).layoutUprightDecorations(3f, 12f, 1.17f, 20f, 14f, 11f));
        // landscape phone: the track is too short
        assertNull(wide(120f, 248f).layoutUprightDecorations(3.9f, 5.3f, 1.17f, 20f, 14f, 11f));
        // never for the horizontal slider
        assertNull(horizontal().layoutUprightDecorations(3f, 3f, 1.17f, 20f, 14f, 11f));
    }

    @Test
    public void uprightDecorationsNeverOverlap() {
        for (float thickness = 86f; thickness <= 180f; thickness += 8f) {
            for (float length = 150f; length <= 900f; length += 10f) {
                for (float widthPerSize = 1f; widthPerSize <= 12f; widthPerSize += 0.5f) {
                    assertUprightValid(wide(thickness, length), widthPerSize, 3f);
                    assertUprightValid(wide(thickness, length), 3f, widthPerSize);
                }
            }
        }
    }

    private static void assertUprightValid(AlarmSliderGeometry g, float stopWidthPerSize,
                                           float snoozeWidthPerSize) {
        Decorations d = g.layoutUprightDecorations(stopWidthPerSize, snoozeWidthPerSize,
                1.17f, 20f, 14f, 11f);
        if (d != null) {
            assertUprightValid(g, d, stopWidthPerSize, snoozeWidthPerSize, 1.17f);
        }
    }

    private static void assertUprightValid(AlarmSliderGeometry g, Decorations d,
                                           float stopWidthPerSize, float snoozeWidthPerSize,
                                           float heightPerSize) {
        assertTrue(d.upright && d.showIcons && d.hintCount > 0);
        assertTrue(d.textSize >= 11f && d.textSize <= 20f + DELTA);
        float halfHeight = heightPerSize * d.textSize / 2f;
        float halfIcon = g.getIconSize() / 2f;
        float limit = g.getRestPosition() - g.getHintExtent(d.hintCount) + DELTA;
        // stop end: label, icon, hints
        float stopLabelStart = d.stopLabelOffset - halfHeight;
        assertTrue(stopLabelStart > 0f);
        assertTrue(d.stopLabelOffset + halfHeight <= d.stopIconOffset - halfIcon + DELTA);
        assertTrue(d.stopIconOffset + halfIcon <= limit);
        // snooze end: icon, label, hints
        assertTrue(d.snoozeIconOffset - halfIcon > 0f);
        float snoozeLabelStart = d.snoozeLabelOffset - halfHeight;
        assertTrue(d.snoozeIconOffset + halfIcon <= snoozeLabelStart + DELTA);
        assertTrue(d.snoozeLabelOffset + halfHeight <= limit);
        // labels are inside of the rounded ends of the track
        assertInsideTrack(g, stopLabelStart, stopWidthPerSize * d.textSize / 2f);
        assertInsideTrack(g, snoozeLabelStart, snoozeWidthPerSize * d.textSize / 2f);
    }

    private static void assertInsideTrack(AlarmSliderGeometry g, float start, float halfWidth) {
        float radius = g.getThickness() / 2f;
        float fromCenter = Math.max(0f, radius - start);
        float chord = (float) Math.sqrt(Math.max(0f, radius * radius - fromCenter * fromCenter));
        assertTrue(halfWidth < chord + DELTA);
    }
}
