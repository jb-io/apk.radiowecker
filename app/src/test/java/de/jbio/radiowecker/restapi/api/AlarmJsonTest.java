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

package de.jbio.radiowecker.restapi.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.time.ZoneId;
import java.util.TimeZone;

import de.jbio.radiowecker.models.SimpleTime;
import de.jbio.radiowecker.restapi.http.HttpException;

public class AlarmJsonTest {

    // Monday, 2026-12-07T06:30:00Z
    static final long NOW = 1796625000000L;
    private static final int MONDAY = 1 << 1;
    private static final int FRIDAY = 1 << 5;
    private static final int SUNDAY = 1;

    private final AlarmJson alarmJson = new AlarmJson(ZoneId.of("UTC"));
    private TimeZone defaultTimeZone;

    @Before
    public void setUp() {
        defaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
    }

    @After
    public void tearDown() {
        TimeZone.setDefault(defaultTimeZone);
    }

    private static SimpleTime alarm() {
        SimpleTime alarm = new SimpleTime(3L, 7, 15, MONDAY | FRIDAY);
        alarm.name = "Work";
        alarm.isActive = true;
        alarm.vibrate = true;
        alarm.radioStationIndex = 1;
        alarm.soundUri = "content://media/internal/audio/media/12";
        return alarm;
    }

    private static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }

    private AlarmPatch parse(String text, AlarmJson.Mode mode) throws HttpException {
        return alarmJson.parse(json(text), mode);
    }

    private void assertInvalid(String text, AlarmJson.Mode mode) {
        try {
            parse(text, mode);
            fail("Expected 400 for " + text);
        } catch (HttpException e) {
            assertEquals(400, e.getStatus());
        }
    }

    @Test
    public void serializesAlarm() {
        JsonObject json = alarmJson.toJson(alarm(), "Radio One", NOW);
        assertEquals(3, json.get("id").getAsLong());
        assertEquals("Work", json.get("name").getAsString());
        assertEquals("07:15", json.get("time").getAsString());
        assertEquals(7, json.get("hour").getAsInt());
        assertEquals(15, json.get("minute").getAsInt());
        assertTrue(json.get("enabled").getAsBoolean());
        assertTrue(json.get("recurring").getAsBoolean());
        assertEquals("[\"MONDAY\",\"FRIDAY\"]", json.get("days").toString());
        assertTrue(json.get("vibrate").getAsBoolean());
        assertEquals(1, json.get("radioStationIndex").getAsInt());
        assertEquals("Radio One", json.get("radioStationName").getAsString());
        assertEquals("content://media/internal/audio/media/12",
                json.get("alarmSound").getAsString());
        assertEquals("2026-12-07T07:15:00Z", json.get("nextAlarm").getAsString());
        assertEquals(NOW + 45 * 60_000L, json.get("nextAlarmMillis").getAsLong());
        assertTrue(json.get("notBefore").isJsonNull());
    }

    @Test
    public void disabledAlarmHasNoNextAlarm() {
        SimpleTime alarm = alarm();
        alarm.isActive = false;
        JsonObject json = alarmJson.toJson(alarm, null, NOW);
        assertTrue(json.get("nextAlarm").isJsonNull());
        assertTrue(json.get("nextAlarmMillis").isJsonNull());
        assertTrue(json.get("radioStationName").isJsonNull());
    }

    @Test
    public void showsOnlyFutureNotBefore() {
        SimpleTime alarm = alarm();
        alarm.nextEventAfter = NOW + 86_400_000L;
        assertEquals("2026-12-08T06:30:00Z",
                alarmJson.toJson(alarm, null, NOW).get("notBefore").getAsString());
        alarm.nextEventAfter = NOW - 1000L;
        assertTrue(alarmJson.toJson(alarm, null, NOW).get("notBefore").isJsonNull());
    }

    @Test
    public void nextAlarmRespectsNotBefore() {
        SimpleTime alarm = alarm();
        // skip today's alarm: the next one is on Friday
        alarm.nextEventAfter = NOW + 45 * 60_000L;
        assertEquals(NOW + (4 * 24 * 60 + 45) * 60_000L,
                (long) alarmJson.nextAlarmMillis(alarm, NOW));
    }

    @Test
    public void createRequiresTime() throws Exception {
        assertInvalid("{\"name\":\"x\"}", AlarmJson.Mode.CREATE);
        assertInvalid("{\"hour\":7}", AlarmJson.Mode.REPLACE);
        AlarmPatch patch = parse("{\"hour\":7,\"minute\":30}", AlarmJson.Mode.CREATE);
        assertEquals(Integer.valueOf(7), patch.hour);
        assertEquals(Integer.valueOf(30), patch.minute);
        assertEquals(Integer.valueOf(7), parse("{\"hour\":7}", AlarmJson.Mode.PATCH).hour);
    }

    @Test
    public void acceptsTimeString() throws Exception {
        AlarmPatch patch = parse("{\"time\":\"6:05\"}", AlarmJson.Mode.CREATE);
        assertEquals(Integer.valueOf(6), patch.hour);
        assertEquals(Integer.valueOf(5), patch.minute);
        // consistent duplicates (e.g. a GET response sent back) are fine
        parse("{\"time\":\"06:05\",\"hour\":6,\"minute\":5}", AlarmJson.Mode.REPLACE);
        assertInvalid("{\"time\":\"06:05\",\"hour\":7}", AlarmJson.Mode.PATCH);
        assertInvalid("{\"time\":\"24:00\"}", AlarmJson.Mode.PATCH);
        assertInvalid("{\"time\":\"7\"}", AlarmJson.Mode.PATCH);
        assertInvalid("{\"time\":700}", AlarmJson.Mode.PATCH);
    }

    @Test
    public void validatesHourAndMinute() {
        assertInvalid("{\"hour\":24,\"minute\":0}", AlarmJson.Mode.CREATE);
        assertInvalid("{\"hour\":-1,\"minute\":0}", AlarmJson.Mode.CREATE);
        assertInvalid("{\"hour\":7,\"minute\":60}", AlarmJson.Mode.CREATE);
        assertInvalid("{\"hour\":7.5,\"minute\":0}", AlarmJson.Mode.CREATE);
        assertInvalid("{\"hour\":\"7\",\"minute\":0}", AlarmJson.Mode.CREATE);
        assertInvalid("{\"hour\":null,\"minute\":0}", AlarmJson.Mode.CREATE);
        assertInvalid("{\"hour\":1e10,\"minute\":0}", AlarmJson.Mode.CREATE);
    }

    @Test
    public void parsesDays() throws Exception {
        assertEquals(Integer.valueOf(MONDAY | FRIDAY | SUNDAY),
                parse("{\"days\":[\"MO\",\"friday\",\"Su\",\"MO\"]}", AlarmJson.Mode.PATCH)
                        .recurringDays);
        assertEquals(Integer.valueOf(0),
                parse("{\"days\":[]}", AlarmJson.Mode.PATCH).recurringDays);
        assertEquals(Integer.valueOf(0),
                parse("{\"days\":null}", AlarmJson.Mode.PATCH).recurringDays);
        assertInvalid("{\"days\":[\"XX\"]}", AlarmJson.Mode.PATCH);
        assertInvalid("{\"days\":[1]}", AlarmJson.Mode.PATCH);
        assertInvalid("{\"days\":\"MO\"}", AlarmJson.Mode.PATCH);
        assertInvalid("{\"days\":[\"MO\",\"MO\",\"MO\",\"MO\",\"MO\",\"MO\",\"MO\",\"MO\","
                + "\"MO\",\"MO\",\"MO\",\"MO\",\"MO\",\"MO\",\"MO\"]}", AlarmJson.Mode.PATCH);
    }

    @Test
    public void validatesBooleans() throws Exception {
        AlarmPatch patch = parse("{\"enabled\":false,\"vibrate\":true}", AlarmJson.Mode.PATCH);
        assertFalse(patch.enabled);
        assertTrue(patch.vibrate);
        assertInvalid("{\"enabled\":\"false\"}", AlarmJson.Mode.PATCH);
        assertInvalid("{\"vibrate\":1}", AlarmJson.Mode.PATCH);
    }

    @Test
    public void validatesName() throws Exception {
        assertEquals("Work", parse("{\"name\":\"  Work \"}", AlarmJson.Mode.PATCH).name);
        AlarmPatch patch = parse("{\"name\":null}", AlarmJson.Mode.PATCH);
        assertTrue(patch.hasName);
        assertNull(patch.name);
        StringBuilder longName = new StringBuilder();
        for (int i = 0; i <= AlarmJson.MAX_NAME_LENGTH; i++) {
            longName.append('x');
        }
        assertInvalid("{\"name\":\"" + longName + "\"}", AlarmJson.Mode.PATCH);
        assertInvalid("{\"name\":42}", AlarmJson.Mode.PATCH);
    }

    @Test
    public void validatesRadioStationIndex() throws Exception {
        assertEquals(Integer.valueOf(-1),
                parse("{\"radioStationIndex\":null}", AlarmJson.Mode.PATCH).radioStationIndex);
        assertNull(parse("{\"radioStationIndex\":-1}", AlarmJson.Mode.PATCH)
                .getRadioStationIndex());
        assertEquals(Integer.valueOf(5),
                parse("{\"radioStationIndex\":5}", AlarmJson.Mode.PATCH).getRadioStationIndex());
        assertInvalid("{\"radioStationIndex\":6}", AlarmJson.Mode.PATCH);
        assertInvalid("{\"radioStationIndex\":-2}", AlarmJson.Mode.PATCH);
    }

    @Test
    public void validatesAlarmSound() throws Exception {
        String uri = "content://media/external/audio/media/5";
        assertEquals(uri, parse("{\"alarmSound\":\"" + uri + "\"}", AlarmJson.Mode.PATCH)
                .soundUri);
        assertNull(parse("{\"alarmSound\":\"\"}", AlarmJson.Mode.PATCH).soundUri);
        assertNull(parse("{\"alarmSound\":null}", AlarmJson.Mode.PATCH).soundUri);
        assertInvalid("{\"alarmSound\":\"https://example.com/a.mp3\"}", AlarmJson.Mode.PATCH);
        assertInvalid("{\"alarmSound\":\"content://a b\"}", AlarmJson.Mode.PATCH);
        assertInvalid("{\"alarmSound\":\"nonsense\"}", AlarmJson.Mode.PATCH);
    }

    @Test
    public void parsesNotBefore() throws Exception {
        assertEquals(Long.valueOf(1796774400000L),
                parse("{\"notBefore\":\"2026-12-09\"}", AlarmJson.Mode.PATCH).notBefore);
        assertEquals(Long.valueOf(NOW),
                parse("{\"notBefore\":\"2026-12-07T07:30:00+01:00\"}", AlarmJson.Mode.PATCH)
                        .notBefore);
        AlarmPatch patch = parse("{\"notBefore\":null}", AlarmJson.Mode.PATCH);
        assertTrue(patch.hasNotBefore);
        assertNull(patch.notBefore);
        assertInvalid("{\"notBefore\":\"tomorrow\"}", AlarmJson.Mode.PATCH);
        assertInvalid("{\"notBefore\":\"2026-13-01\"}", AlarmJson.Mode.PATCH);
        assertInvalid("{\"notBefore\":\"2026-12-07T07:30:00\"}", AlarmJson.Mode.PATCH);
    }

    @Test
    public void rejectsUnknownButIgnoresReadOnlyFields() throws Exception {
        assertInvalid("{\"enabeld\":true}", AlarmJson.Mode.PATCH);
        AlarmPatch patch = parse("{\"id\":99,\"nextAlarm\":null,\"recurring\":true,"
                + "\"radioStationName\":\"x\",\"second\":3,\"autoSnoozeCount\":1,"
                + "\"nextAlarmMillis\":1}", AlarmJson.Mode.PATCH);
        assertNull(patch.hour);
    }

    @Test
    public void acceptsOwnOutputForReplace() throws Exception {
        JsonObject json = alarmJson.toJson(alarm(), "Radio One", NOW);
        AlarmPatch patch = alarmJson.parse(json, AlarmJson.Mode.REPLACE);
        SimpleTime copy = new SimpleTime();
        patch.applyTo(copy);
        assertEquals(7, copy.hour);
        assertEquals(15, copy.min);
        assertEquals(MONDAY | FRIDAY, copy.recurringDays);
        assertTrue(copy.isActive);
        assertTrue(copy.vibrate);
        assertEquals(1, copy.radioStationIndex);
        assertEquals("Work", copy.name);
        assertEquals("content://media/internal/audio/media/12", copy.soundUri);
    }

    @Test
    public void patchChangesOnlyGivenFields() throws Exception {
        SimpleTime alarm = alarm();
        alarm.nextEventAfter = 123L;
        parse("{\"enabled\":false}", AlarmJson.Mode.PATCH).applyTo(alarm);
        assertFalse(alarm.isActive);
        assertEquals(7, alarm.hour);
        assertEquals("Work", alarm.name);
        assertEquals(Long.valueOf(123L), alarm.nextEventAfter);
        assertEquals("content://media/internal/audio/media/12", alarm.soundUri);
    }

    @Test
    public void completesWithDefaults() throws Exception {
        AlarmPatch patch = parse("{\"hour\":6,\"minute\":0}", AlarmJson.Mode.CREATE);
        patch.completeWithDefaults(new RestApiBackend.AlarmDefaults("Alarm", "content://d", 2));
        SimpleTime alarm = alarm();
        alarm.nextEventAfter = 123L;
        patch.applyTo(alarm);
        assertEquals("Alarm", alarm.name);
        assertEquals("content://d", alarm.soundUri);
        assertEquals(2, alarm.radioStationIndex);
        assertEquals(0, alarm.recurringDays);
        assertTrue(alarm.isActive);
        assertFalse(alarm.vibrate);
        assertNull(alarm.nextEventAfter);
    }
}
