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

package de.jbio.radiowecker.alarmevents;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

public class AlarmEventsTest {

    @Before
    public void resetRingingState() {
        AlarmEvents.endRinging();
    }

    @Test
    public void noEndEventWithoutRingingAlarm() {
        assertFalse(AlarmEvents.endRinging());
    }

    @Test
    public void onlyOneEndEventPerRingingAlarm() {
        AlarmEvents.alarmStarted(null, null);
        AlarmEvents.alarmStopped(null, null);
        // e.g. AlarmHandlerService stops a radio alarm already stopped in RadioStreamService
        assertFalse(AlarmEvents.endRinging());
    }

    @Test
    public void everyRingingAlarmGetsOneEndEvent() {
        AlarmEvents.alarmStarted(null, null);
        assertTrue(AlarmEvents.endRinging());
        AlarmEvents.alarmStarted(null, null);
        assertTrue(AlarmEvents.endRinging());
        assertFalse(AlarmEvents.endRinging());
    }
}
