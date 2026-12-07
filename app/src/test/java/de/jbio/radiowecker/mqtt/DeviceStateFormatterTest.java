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

package de.jbio.radiowecker.mqtt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.time.ZoneId;
import java.util.List;

public class DeviceStateFormatterTest {

    private static DeviceState sample() {
        DeviceState state = new DeviceState();
        state.triggers.add("start");
        state.triggers.add("alarm");
        state.timestampMillis = 1796625000000L;
        state.soc = 80;
        state.charging = true;
        state.chargeStatus = "charging";
        state.powerSource = "usb";
        state.temperatureC = 25.5;
        state.voltageMv = 4120;
        state.chargeRecommended = false;
        state.chargeLower = 20;
        state.chargeUpper = 80;
        state.displayOn = true;
        state.uptimeSeconds = 182;
        state.radioPlaying = true;
        state.radioStation = "Radio One";
        state.nextAlarm = "2026-12-08T07:00:00Z";
        state.nextAlarmId = 3L;
        state.appVersion = "2.11.49";
        return state;
    }

    @Test
    public void toJsonUsesTheDeviceInfoFieldNames() {
        JsonObject json = new DeviceStateFormatter(ZoneId.of("UTC")).toJson(sample());
        assertEquals("2026-12-07T06:30:00Z", json.get("timestamp").getAsString());
        assertEquals("alarm,start", json.get("trigger").getAsString());
        assertEquals(80, json.get("soc").getAsInt());
        assertTrue(json.get("display_on").getAsBoolean());
        assertTrue(json.get("charging").getAsBoolean());
        assertEquals("charging", json.get("charge_status").getAsString());
        assertEquals("usb", json.get("power_source").getAsString());
        assertTrue(json.get("usb_power").getAsBoolean());
        assertEquals(182, json.get("uptime_s").getAsLong());
        assertEquals("0d 00:03:02", json.get("uptime").getAsString());
        assertFalse(json.get("charge_recommended").getAsBoolean());
        assertEquals(20, json.getAsJsonObject("charge_limits").get("lower").getAsInt());
        assertEquals(80, json.getAsJsonObject("charge_limits").get("upper").getAsInt());
        assertEquals(25.5, json.get("temperature_c").getAsDouble(), 0.001);
        assertEquals(4120, json.get("voltage_mv").getAsInt());
        assertTrue(json.get("radio_playing").getAsBoolean());
        assertEquals("Radio One", json.get("radio_station").getAsString());
        assertTrue(json.get("radio_title").isJsonNull());
        assertFalse(json.get("alarm_ringing").getAsBoolean());
        assertEquals("2026-12-08T07:00:00Z", json.get("next_alarm").getAsString());
        assertEquals(3, json.get("next_alarm_id").getAsLong());
    }

    @Test
    public void flattenCreatesSubTopicsAndNullValues() {
        DeviceState state = sample();
        state.soc = null;
        JsonObject json = new DeviceStateFormatter(ZoneId.of("UTC")).toJson(state);
        List<String[]> fields = DeviceStateFormatter.flatten(json);
        assertEquals("null", find(fields, "soc"));
        assertEquals("true", find(fields, "charging"));
        assertEquals("20", find(fields, "charge_limits/lower"));
        assertEquals("80", find(fields, "charge_limits/upper"));
        assertEquals("Radio One", find(fields, "radio_station"));
        assertNull(find(fields, "charge_limits"));
    }

    private static String find(List<String[]> fields, String path) {
        for (String[] field : fields) {
            if (field[0].equals(path)) return field[1];
        }
        return null;
    }

    @Test
    public void formatUptime() {
        assertEquals("0d 00:00:00", DeviceStateFormatter.formatUptime(0));
        assertEquals("1d 01:01:01", DeviceStateFormatter.formatUptime(90061));
    }

    @Test
    public void batteryMappings() {
        assertEquals("ac", DeviceStateFormatter.powerSource(1));
        assertEquals("usb", DeviceStateFormatter.powerSource(2));
        assertEquals("wireless", DeviceStateFormatter.powerSource(4));
        assertEquals("dock", DeviceStateFormatter.powerSource(8));
        assertEquals("other", DeviceStateFormatter.powerSource(16));
        assertEquals("none", DeviceStateFormatter.powerSource(0));
        assertEquals("charging", DeviceStateFormatter.chargeStatus(2));
        assertEquals("discharging", DeviceStateFormatter.chargeStatus(3));
        assertEquals("not_charging", DeviceStateFormatter.chargeStatus(4));
        assertEquals("full", DeviceStateFormatter.chargeStatus(5));
        assertEquals("unknown", DeviceStateFormatter.chargeStatus(1));
    }

    @Test
    public void applyAlarmStatus() {
        DeviceState state = new DeviceState();
        JsonObject status = JsonParser.parseString("{\"alarmRinging\":true,"
                + "\"ringingAlarm\":{\"id\":4},"
                + "\"nextAlarm\":{\"id\":5,\"nextAlarm\":\"2026-12-08T07:00:00Z\"}}")
                .getAsJsonObject();
        DeviceStateFormatter.applyAlarmStatus(state, status);
        assertTrue(state.alarmRinging);
        assertEquals(Long.valueOf(4), state.ringingAlarmId);
        assertEquals(Long.valueOf(5), state.nextAlarmId);
        assertEquals("2026-12-08T07:00:00Z", state.nextAlarm);

        JsonObject idle = JsonParser.parseString(
                "{\"alarmRinging\":false,\"ringingAlarm\":null,\"nextAlarm\":null}"
        ).getAsJsonObject();
        DeviceStateFormatter.applyAlarmStatus(state, idle);
        assertFalse(state.alarmRinging);
        assertNull(state.ringingAlarmId);
        assertNull(state.nextAlarmId);
        assertNull(state.nextAlarm);
    }

    @Test
    public void chargeAdvisorHysteresis() {
        assertEquals(Boolean.TRUE, ChargeAdvisor.recommend(null, 20, 20, 80, false));
        assertEquals(Boolean.FALSE, ChargeAdvisor.recommend(null, 80, 20, 80, true));
        assertEquals(Boolean.TRUE, ChargeAdvisor.recommend(true, 50, 20, 80, false));
        assertEquals(Boolean.FALSE, ChargeAdvisor.recommend(false, 50, 20, 80, true));
        assertEquals(Boolean.TRUE, ChargeAdvisor.recommend(null, 50, 20, 80, true));
        assertEquals(Boolean.FALSE, ChargeAdvisor.recommend(null, 50, 20, 80, false));
        assertEquals(Boolean.TRUE, ChargeAdvisor.recommend(true, null, 20, 80, false));
        assertNull(ChargeAdvisor.recommend(null, null, 20, 80, false));
    }
}
