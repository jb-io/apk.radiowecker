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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FlashlightTimerTest {

    private static final long NOW = 1_800_000_000_000L;
    private static final long MINUTE = 60_000L;
    private static final long SECOND = 1_000L;

    @Test
    public void clampDurationMinutes() {
        assertEquals(1, FlashlightTimer.clampDurationMinutes(0));
        assertEquals(1, FlashlightTimer.clampDurationMinutes(-5));
        assertEquals(1, FlashlightTimer.clampDurationMinutes(1));
        assertEquals(30, FlashlightTimer.clampDurationMinutes(30));
        assertEquals(60, FlashlightTimer.clampDurationMinutes(60));
        assertEquals(60, FlashlightTimer.clampDurationMinutes(61));
    }

    @Test
    public void clampBrightnessPercent() {
        assertEquals(1, FlashlightTimer.clampBrightnessPercent(0));
        assertEquals(50, FlashlightTimer.clampBrightnessPercent(50));
        assertEquals(100, FlashlightTimer.clampBrightnessPercent(150));
    }

    @Test
    public void isDimmable() {
        assertFalse(FlashlightTimer.isDimmable(0));
        assertFalse(FlashlightTimer.isDimmable(1));
        assertTrue(FlashlightTimer.isDimmable(2));
    }

    @Test
    public void toStrengthLevelNotDimmable() {
        assertEquals(1, FlashlightTimer.toStrengthLevel(100, 1));
        assertEquals(1, FlashlightTimer.toStrengthLevel(50, 0));
    }

    @Test
    public void toStrengthLevelMapsPercentToRange() {
        assertEquals(10, FlashlightTimer.toStrengthLevel(100, 10));
        assertEquals(5, FlashlightTimer.toStrengthLevel(50, 10));
        assertEquals(1, FlashlightTimer.toStrengthLevel(1, 10));
        assertEquals(1, FlashlightTimer.toStrengthLevel(0, 10));
        assertEquals(10, FlashlightTimer.toStrengthLevel(200, 10));
        assertEquals(1, FlashlightTimer.toStrengthLevel(1, 2));
        assertEquals(2, FlashlightTimer.toStrengthLevel(100, 2));
        assertEquals(128, FlashlightTimer.toStrengthLevel(50, 255));
    }

    @Test
    public void offAtMillisUsesClampedDuration() {
        assertEquals(NOW + 5 * MINUTE, FlashlightTimer.offAtMillis(NOW, 5));
        assertEquals(NOW + MINUTE, FlashlightTimer.offAtMillis(NOW, 0));
        assertEquals(NOW + 60 * MINUTE, FlashlightTimer.offAtMillis(NOW, 120));
    }

    @Test
    public void isTimerRunning() {
        assertFalse(FlashlightTimer.isTimerRunning(FlashlightTimer.NO_TIMER, NOW));
        assertFalse(FlashlightTimer.isTimerRunning(NOW, NOW));
        assertFalse(FlashlightTimer.isTimerRunning(NOW - 1, NOW));
        assertTrue(FlashlightTimer.isTimerRunning(NOW + 1, NOW));
    }

    @Test
    public void remainingMinutesRoundsUp() {
        assertEquals(5, FlashlightTimer.remainingMinutes(NOW + 5 * MINUTE, NOW));
        assertEquals(5, FlashlightTimer.remainingMinutes(NOW + 4 * MINUTE + 1, NOW));
        assertEquals(1, FlashlightTimer.remainingMinutes(NOW + 1, NOW));
        assertEquals(0, FlashlightTimer.remainingMinutes(NOW, NOW));
        assertEquals(0, FlashlightTimer.remainingMinutes(FlashlightTimer.NO_TIMER, NOW));
    }

    @Test
    public void remainingSecondsRoundsUp() {
        assertEquals(300, FlashlightTimer.remainingSeconds(NOW + 5 * MINUTE, NOW));
        assertEquals(300, FlashlightTimer.remainingSeconds(NOW + 5 * MINUTE - 999, NOW));
        assertEquals(299, FlashlightTimer.remainingSeconds(NOW + 5 * MINUTE - 1000, NOW));
        assertEquals(1, FlashlightTimer.remainingSeconds(NOW + 1, NOW));
        assertEquals(0, FlashlightTimer.remainingSeconds(NOW, NOW));
        assertEquals(0, FlashlightTimer.remainingSeconds(NOW - SECOND, NOW));
        assertEquals(0, FlashlightTimer.remainingSeconds(FlashlightTimer.NO_TIMER, NOW));
    }

    @Test
    public void formatSecondsUsesMinutesAndSeconds() {
        assertEquals("0:00", FlashlightTimer.formatSeconds(0));
        assertEquals("0:00", FlashlightTimer.formatSeconds(-5));
        assertEquals("0:01", FlashlightTimer.formatSeconds(1));
        assertEquals("0:59", FlashlightTimer.formatSeconds(59));
        assertEquals("1:00", FlashlightTimer.formatSeconds(60));
        assertEquals("4:59", FlashlightTimer.formatSeconds(299));
        assertEquals("10:05", FlashlightTimer.formatSeconds(605));
        assertEquals("59:59", FlashlightTimer.formatSeconds(3599));
    }

    @Test
    public void formatSecondsAddsHoursFromOneHour() {
        assertEquals("1:00:00", FlashlightTimer.formatSeconds(3600));
        assertEquals("1:02:03", FlashlightTimer.formatSeconds(3723));
        assertEquals("10:00:09", FlashlightTimer.formatSeconds(36009));
    }

    @Test
    public void formatRemaining() {
        assertEquals("5:00", FlashlightTimer.formatRemaining(NOW + 5 * MINUTE, NOW));
        assertEquals("4:59", FlashlightTimer.formatRemaining(NOW + 5 * MINUTE - SECOND, NOW));
        assertEquals("1:00:00", FlashlightTimer.formatRemaining(NOW + 60 * MINUTE, NOW));
        assertEquals("0:01", FlashlightTimer.formatRemaining(NOW + 1, NOW));
        assertEquals("", FlashlightTimer.formatRemaining(NOW, NOW));
        assertEquals("", FlashlightTimer.formatRemaining(FlashlightTimer.NO_TIMER, NOW));
    }

    @Test
    public void millisUntilNextTick() {
        assertEquals(SECOND, FlashlightTimer.millisUntilNextTick(NOW + 5 * MINUTE, NOW));
        assertEquals(500, FlashlightTimer.millisUntilNextTick(NOW + 4_500, NOW));
        assertEquals(1, FlashlightTimer.millisUntilNextTick(NOW + 1, NOW));
        assertEquals(0, FlashlightTimer.millisUntilNextTick(NOW, NOW));
        assertEquals(0, FlashlightTimer.millisUntilNextTick(FlashlightTimer.NO_TIMER, NOW));
    }
}
