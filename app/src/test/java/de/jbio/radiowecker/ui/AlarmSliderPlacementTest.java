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

import de.jbio.radiowecker.ui.AlarmSliderPlacement.Box;
import de.jbio.radiowecker.ui.AlarmSliderPlacement.Dimensions;
import de.jbio.radiowecker.ui.AlarmSliderPlacement.VerticalLayout;

public class AlarmSliderPlacementTest {
    private static final Dimensions DIMENSIONS = new Dimensions(64, 176, 520, 8);
    private static final Dimensions WITH_GAP = new Dimensions(64, 176, 520, 8, 24, 96);
    private static final Dimensions VERTICAL = new Dimensions(86, 176, 520, 8, 24, 96);
    /** Current vertical slider, wide enough for upright labels. */
    private static final Dimensions WIDE = new Dimensions(120, 176, 520, 8, 24, 96);
    private static final int NO_LIMIT = Integer.MAX_VALUE;

    @Test
    public void horizontalIsCenteredAndLimitedInLength() {
        Box box = AlarmSliderPlacement.horizontal(1000, 900, 60, NO_LIMIT, 0, DIMENSIONS);
        assertEquals(520, box.width());
        assertEquals(64, box.height());
        assertEquals(240, box.left);
        // thicker than the band: keeps the margin to the bottom of the band, grows upwards
        assertEquals(952, box.bottom);
        assertEquals(888, box.top);
    }

    @Test
    public void horizontalFitsSmallScreensAndInsets() {
        Box box = AlarmSliderPlacement.horizontal(360, 600, 60, NO_LIMIT, 20, DIMENSIONS);
        assertEquals(360 - 2 * (20 + 8), box.width());
        assertEquals(28, box.left);
    }

    @Test
    public void horizontalIsCenteredInHighBand() {
        Box box = AlarmSliderPlacement.horizontal(1000, 0, 100, NO_LIMIT, 0, DIMENSIONS);
        assertEquals(18, box.top);
        assertEquals(82, box.bottom);
    }

    @Test
    public void horizontalKeepsBottomGapToTheBand() {
        Box box = AlarmSliderPlacement.horizontal(1000, 900, 60, NO_LIMIT, 0, WITH_GAP);
        assertEquals(960 - 24, box.bottom);
        assertEquals(960 - 24 - 64, box.top);
    }

    @Test
    public void horizontalStaysClearOfTheGestureArea() {
        // the system gesture area starts at 940, the margin is kept to it
        Box box = AlarmSliderPlacement.horizontal(1000, 900, 60, 940, 0, WITH_GAP);
        assertEquals(932, box.bottom);
        assertEquals(64, box.height());
    }

    @Test
    public void clockAreaAboveHorizontalSlider() {
        Box content = new Box(0, 40, 1000, 900);
        Box slider = new Box(240, 872, 760, 936);
        Box area = AlarmSliderPlacement.clockAreaAbove(content, slider, 8);
        assertEquals(new Box(0, 40, 1000, 864), area);
        assertFalse(area.intersects(slider));
        // a slider below the content area does not restrict the clock
        assertNull(AlarmSliderPlacement.clockAreaAbove(content, new Box(0, 910, 10, 950), 8));
    }

    @Test
    public void verticalLengthIsAtLeastSixtyPercentOfTheWindow() {
        assertEquals(549, AlarmSliderPlacement.verticalLength(915, VERTICAL));
        assertEquals(248, AlarmSliderPlacement.verticalLength(412, VERTICAL));
        // the minimum length wins on very low windows
        assertEquals(176, AlarmSliderPlacement.verticalLength(200, VERTICAL));
    }

    @Test
    public void verticalPortraitMovesClockAboveTheSlider() {
        Box window = new Box(0, 0, 412, 915);
        Box content = new Box(0, 48, 412, 855);
        VerticalLayout layout = AlarmSliderPlacement.vertical(
                content, window, 0, 915, 300, 150, null, VERTICAL);
        assertNotNull(layout);
        Box slider = layout.slider;
        assertTrue(layout.above);
        // horizontally centered below the clock
        assertEquals(163, slider.left);
        assertEquals(86, slider.width());
        assertEquals(412 - slider.right, slider.left);
        assertEquals(549, slider.height());
        assertEquals(855 - 8, slider.bottom);
        assertEquals(new Box(0, 48, 412, slider.top - 8), layout.clockArea);
        assertFalse(layout.clockArea.intersects(slider));
    }

    @Test
    public void verticalPortraitCentersTheWideSlider() {
        // phone and tablet in portrait
        int[][] windows = {{412, 915}, {800, 1280}};
        for (int[] window : windows) {
            int width = window[0];
            int height = window[1];
            Box content = new Box(0, 48, width, height - 60);
            VerticalLayout layout = AlarmSliderPlacement.vertical(content,
                    new Box(0, 0, width, height), 0, height, 300, 150, null, WIDE);
            assertNotNull(layout);
            assertTrue(layout.above);
            Box slider = layout.slider;
            assertEquals(120, slider.width());
            assertEquals(width - slider.right, slider.left, 1);
            assertTrue(slider.height() >= Math.ceil(height * 0.6));
            assertFalse(layout.clockArea.intersects(slider));
            assertEquals(new Box(0, 48, width, slider.top - 8), layout.clockArea);
        }
    }

    @Test
    public void verticalPortraitIsCenteredBetweenCutouts() {
        // e.g. a cutout at the left: centered in the safe area
        Box content = new Box(0, 48, 412, 855);
        VerticalLayout layout = AlarmSliderPlacement.vertical(content,
                new Box(40, 0, 412, 915), 0, 915, 300, 150, null, WIDE);
        assertNotNull(layout);
        assertEquals(404 - layout.slider.right, layout.slider.left - 48, 1);
        // side insets are kept on both sides
        layout = AlarmSliderPlacement.vertical(content,
                new Box(0, 0, 412, 915), 30, 915, 300, 150, null, WIDE);
        assertNotNull(layout);
        assertEquals(412 - layout.slider.right, layout.slider.left, 1);
    }

    @Test
    public void verticalLandscapeKeepsTheWideSliderAtTheEnd() {
        Box window = new Box(0, 0, 915, 412);
        Box content = new Box(0, 48, 915, 352);
        VerticalLayout layout = AlarmSliderPlacement.vertical(
                content, window, 0, 412, 400, 150, null, WIDE);
        assertNotNull(layout);
        assertFalse(layout.above);
        assertEquals(915 - 8, layout.slider.right);
        assertEquals(120, layout.slider.width());
        assertFalse(layout.clockArea.intersects(layout.slider));
    }

    @Test
    public void verticalLandscapeMovesClockAside() {
        Box window = new Box(0, 0, 915, 412);
        Box content = new Box(0, 48, 915, 352);
        VerticalLayout layout = AlarmSliderPlacement.vertical(
                content, window, 0, 412, 400, 150, null, VERTICAL);
        assertNotNull(layout);
        Box slider = layout.slider;
        assertEquals(915 - 8, slider.right);
        assertEquals(248, slider.height());
        // vertically centered in the content area
        assertEquals(48 + (304 - 248) / 2, slider.top);
        assertEquals(new Box(0, 48, slider.left - 8, 352), layout.clockArea);
        assertFalse(layout.clockArea.intersects(slider));
    }

    @Test
    public void verticalReachesIntoThePanelsOfLowContentAreas() {
        Box window = new Box(0, 0, 915, 412);
        Box content = new Box(0, 100, 915, 300);
        VerticalLayout layout = AlarmSliderPlacement.vertical(
                content, window, 0, 412, 400, 150, null, VERTICAL);
        assertNotNull(layout);
        assertEquals(248, layout.slider.height());
        assertEquals(76, layout.slider.top);
        assertTrue(layout.slider.top >= window.top + 8);
        assertTrue(layout.slider.bottom <= window.bottom - 8);
    }

    @Test
    public void verticalRespectsInsetsAndCutouts() {
        // cutout at the right, gesture area at the bottom
        Box safe = new Box(0, 0, 875, 380);
        Box content = new Box(0, 48, 915, 352);
        VerticalLayout layout = AlarmSliderPlacement.vertical(
                content, safe, 0, 412, 400, 150, null, VERTICAL);
        assertNotNull(layout);
        assertEquals(875 - 8, layout.slider.right);
        assertTrue(layout.slider.bottom <= safe.bottom - 8);

        layout = AlarmSliderPlacement.vertical(
                content, new Box(0, 0, 915, 412), 40, 412, 400, 150, null, VERTICAL);
        assertNotNull(layout);
        assertEquals(915 - 40 - 8, layout.slider.right);
    }

    @Test
    public void verticalWithUnknownClockFollowsTheContentShape() {
        Box portrait = new Box(0, 48, 412, 855);
        VerticalLayout layout = AlarmSliderPlacement.vertical(
                portrait, new Box(0, 0, 412, 915), 0, 915, 0, 0, null, VERTICAL);
        assertNotNull(layout);
        assertEquals(855 - 8, layout.slider.bottom);
        assertEquals(412, layout.clockArea.width());
    }

    @Test
    public void verticalChoosesTheLayoutWithTheLargerClock() {
        Box window = new Box(0, 0, 412, 915);
        Box content = new Box(0, 48, 412, 855);
        // a square clock is larger beside the slider, even in portrait
        VerticalLayout layout = AlarmSliderPlacement.vertical(
                content, window, 0, 915, 200, 200, null, VERTICAL);
        assertNotNull(layout);
        assertFalse(layout.above);
        assertEquals(new Box(0, 48, layout.slider.left - 8, 855), layout.clockArea);
    }

    @Test
    public void verticalKeepsThePreviousLayoutIfTheOtherIsHardlyBetter() {
        Box window = new Box(0, 0, 412, 915);
        Box content = new Box(0, 48, 412, 855);
        // above: scale 0.968, beside: scale 0.939
        VerticalLayout above = AlarmSliderPlacement.vertical(
                content, window, 0, 915, 330, 250, null, VERTICAL);
        assertNotNull(above);
        assertTrue(above.above);
        VerticalLayout beside = AlarmSliderPlacement.vertical(
                content, window, 0, 915, 200, 200, null, VERTICAL);
        assertNotNull(beside);
        VerticalLayout kept = AlarmSliderPlacement.vertical(
                content, window, 0, 915, 330, 250, beside, VERTICAL);
        assertNotNull(kept);
        assertFalse(kept.above);
        // a clearly better layout is still used
        VerticalLayout switched = AlarmSliderPlacement.vertical(
                content, window, 0, 915, 200, 200, above, VERTICAL);
        assertNotNull(switched);
        assertFalse(switched.above);
    }

    @Test
    public void verticalReturnsNullWithoutRoomForTheClock() {
        // e.g. a narrow split screen window: the horizontal slider is used instead
        Box content = new Box(0, 0, 150, 250);
        assertNull(AlarmSliderPlacement.vertical(
                content, new Box(0, 0, 150, 300), 0, 300, 100, 50, null, VERTICAL));
    }

    @Test
    public void verticalReturnsNullIfTheWindowIsTooLow() {
        Box content = new Box(0, 20, 800, 150);
        assertNull(AlarmSliderPlacement.vertical(
                content, new Box(0, 0, 800, 170), 0, 170, 100, 50, null, VERTICAL));
    }

    @Test
    public void verticalNeverOverlapsAndSpansSixtyPercent() {
        for (int width = 300; width <= 2000; width += 85) {
            for (int height = 300; height <= 2000; height += 85) {
                for (int clock = 0; clock <= 2; clock++) {
                    assertValidVerticalLayout(width, height, clock * 200, clock * 90, VERTICAL);
                    assertValidVerticalLayout(width, height, clock * 200, clock * 90, WIDE);
                }
            }
        }
    }

    private static void assertValidVerticalLayout(int width, int height,
                                                  int clockWidth, int clockHeight,
                                                  Dimensions dimensions) {
        Box safe = new Box(0, 24, width, height - 32);
        Box content = new Box(0, 48, width, height - 60);
        VerticalLayout layout = AlarmSliderPlacement.vertical(
                content, safe, 0, height, clockWidth, clockHeight, null, dimensions);
        if (layout == null) return;
        Box slider = layout.slider;
        Box area = layout.clockArea;
        assertTrue(slider.height() >= Math.ceil(height * 0.6));
        assertTrue(slider.top >= safe.top + 8 && slider.bottom <= safe.bottom - 8);
        assertTrue(slider.left >= safe.left + 8 && slider.right <= safe.right - 8);
        assertFalse(area.intersects(slider));
        assertTrue(area.width() >= 96 && area.height() >= 96);
        assertTrue(area.left >= content.left && area.right <= content.right);
        assertTrue(area.top >= content.top && area.bottom <= content.bottom);
        assertEquals(dimensions.thickness, slider.width());
        if (layout.above) {
            assertEquals(width - slider.right, slider.left, 1);
        } else {
            assertEquals(width - 8, slider.right);
        }
    }

    @Test
    public void fitScaleKeepsTheClockInsideTheArea() {
        Box area = new Box(0, 0, 400, 200);
        assertEquals(1.f, AlarmSliderPlacement.fitScale(area, 400, 100), 1e-6f);
        assertEquals(0.5f, AlarmSliderPlacement.fitScale(area, 200, 400), 1e-6f);
        assertEquals(Float.MAX_VALUE, AlarmSliderPlacement.fitScale(area, 0, 100), 0.f);
    }
}
