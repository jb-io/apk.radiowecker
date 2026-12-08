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
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AlarmSliderColorsTest {
    private static final int NIGHT_BLUE = 0xFF1E3A8A;

    @Test
    public void luminanceOfBlackAndWhite() {
        assertEquals(0.0, AlarmSliderColors.luminance(0xFF000000), 1e-9);
        assertEquals(1.0, AlarmSliderColors.luminance(0xFFFFFFFF), 1e-9);
    }

    @Test
    public void darkColorIsLightenedJustEnough() {
        assertTrue(AlarmSliderColors.luminance(NIGHT_BLUE) < 0.1);
        int color = AlarmSliderColors.ensureMinLuminance(NIGHT_BLUE, 0.1);
        double luminance = AlarmSliderColors.luminance(color);
        assertTrue(luminance >= 0.1);
        // keeps the dim look instead of turning white
        assertTrue(luminance < 0.11);
        // still blue
        assertTrue((color & 0xFF) > ((color >> 16) & 0xFF));
        assertEquals(0xFF, color >>> 24);
    }

    @Test
    public void brightColorIsUnchanged() {
        assertEquals(0xFF2196F3, AlarmSliderColors.ensureMinLuminance(0xFF2196F3, 0.1));
    }

    @Test
    public void blackBecomesGrey() {
        int color = AlarmSliderColors.ensureMinLuminance(0xFF000000, 0.1);
        assertTrue(AlarmSliderColors.luminance(color) >= 0.1);
        assertEquals((color >> 16) & 0xFF, color & 0xFF);
    }

    @Test
    public void alphaIsKeptAndReplaced() {
        int color = AlarmSliderColors.ensureMinLuminance(0x801E3A8A, 0.1);
        assertEquals(0x80, color >>> 24);
        assertEquals(0x8CFFFFFF, AlarmSliderColors.withAlpha(0xFFFFFFFF, 0x8C));
    }
}
