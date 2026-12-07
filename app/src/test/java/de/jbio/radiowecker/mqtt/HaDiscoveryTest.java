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
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.TreeSet;

public class HaDiscoveryTest {

    private final MqttTopics topics = new MqttTopics("radiowecker/kitchen");
    private final HaDiscovery discovery = new HaDiscovery("homeassistant", "radiowecker-kitchen.1",
            topics, new HaDiscovery.Device("Radiowecker Pixel", "Pixel", "Google", "2.11.49"));

    @Test
    public void nodeId() {
        assertEquals("radiowecker-kitchen_1", HaDiscovery.nodeId("radiowecker-kitchen.1"));
        assertEquals("a_b_c", HaDiscovery.nodeId("a/b+c"));
        assertEquals("homeassistant/status", discovery.statusTopic());
    }

    @Test
    public void staticEntities() {
        List<OutgoingMessage> configs = discovery.staticConfigs();
        JsonObject nextAlarm = find(configs,
                "homeassistant/sensor/radiowecker-kitchen_1/next_alarm/config");
        assertEquals("timestamp", nextAlarm.get("device_class").getAsString());
        assertEquals("radiowecker/kitchen/state", nextAlarm.get("state_topic").getAsString());
        assertEquals("radiowecker-kitchen_1_next_alarm",
                nextAlarm.get("unique_id").getAsString());
        assertEquals("radiowecker/kitchen/availability",
                nextAlarm.get("availability_topic").getAsString());
        JsonObject device = nextAlarm.getAsJsonObject("device");
        assertEquals("radiowecker-kitchen_1",
                device.getAsJsonArray("identifiers").get(0).getAsString());
        assertEquals("2.11.49", device.get("sw_version").getAsString());

        JsonObject stop = find(configs,
                "homeassistant/button/radiowecker-kitchen_1/alarm_stop/config");
        assertEquals("radiowecker/kitchen/cmd/alarm/stop",
                stop.get("command_topic").getAsString());
        assertEquals("PRESS", stop.get("payload_press").getAsString());

        JsonObject battery = find(configs,
                "homeassistant/sensor/radiowecker-kitchen_1/battery/config");
        assertEquals("%", battery.get("unit_of_measurement").getAsString());
        assertEquals("{{ value_json.soc }}", battery.get("value_template").getAsString());

        for (OutgoingMessage message : configs) {
            assertTrue(message.retain);
        }
        assertEquals(configs.size(), discovery.clearStaticConfigs().size());
        for (OutgoingMessage message : discovery.clearStaticConfigs()) {
            assertEquals("", message.payload);
            assertTrue(message.retain);
        }
    }

    @Test
    public void alarmSwitch() {
        OutgoingMessage message = discovery.alarmSwitch(3, "Alarm 07:00");
        assertEquals("homeassistant/switch/radiowecker-kitchen_1/alarm_3/config", message.topic);
        JsonObject json = JsonParser.parseString(message.payload).getAsJsonObject();
        assertEquals("Alarm 07:00", json.get("name").getAsString());
        assertEquals("radiowecker/kitchen/alarms/3", json.get("state_topic").getAsString());
        assertEquals("radiowecker/kitchen/cmd/alarms/3/set",
                json.get("command_topic").getAsString());
        assertEquals("ON", json.get("payload_on").getAsString());
        assertEquals("", discovery.clearAlarmSwitch(3).payload);
    }

    @Test
    public void alarmMessages() {
        JsonArray alarms = JsonParser.parseString("[{\"id\":1,\"time\":\"07:00\",\"name\":\"Work\","
                + "\"enabled\":true},{\"id\":2,\"time\":\"09:30\",\"name\":null}]")
                .getAsJsonArray();
        AlarmMessages result = AlarmMessages.build(topics, discovery, alarms,
                new HashSet<>(Arrays.asList(2L, 5L)));
        assertEquals(new TreeSet<>(Arrays.asList(1L, 2L)), result.ids);
        List<String> topicsOut = new ArrayList<>();
        for (OutgoingMessage message : result.messages) {
            topicsOut.add(message.topic + "=" + (message.payload.isEmpty() ? "<clear>" : "set"));
            assertTrue(message.retain);
        }
        assertTrue(topicsOut.contains("radiowecker/kitchen/alarms=set"));
        assertTrue(topicsOut.contains("radiowecker/kitchen/alarms/1=set"));
        assertTrue(topicsOut.contains("radiowecker/kitchen/alarms/2=set"));
        assertTrue(topicsOut.contains("radiowecker/kitchen/alarms/5=<clear>"));
        assertTrue(topicsOut.contains(
                "homeassistant/switch/radiowecker-kitchen_1/alarm_5/config=<clear>"));
        assertTrue(topicsOut.contains(
                "homeassistant/switch/radiowecker-kitchen_1/alarm_1/config=set"));

        AlarmMessages withoutDiscovery =
                AlarmMessages.build(topics, null, alarms, new HashSet<>());
        assertEquals(3, withoutDiscovery.messages.size());
    }

    @Test
    public void alarmLabel() {
        assertEquals("Alarm 07:00 (Work)", AlarmMessages.label(
                JsonParser.parseString("{\"time\":\"07:00\",\"name\":\"Work\"}")
                        .getAsJsonObject()));
        assertEquals("Alarm 07:00", AlarmMessages.label(
                JsonParser.parseString("{\"time\":\"07:00\",\"name\":\" \"}")
                        .getAsJsonObject()));
    }

    @Test
    public void reconnectBackoff() {
        ReconnectBackoff backoff = new ReconnectBackoff(new Random(1));
        long previous = 0;
        for (int i = 0; i < 20; i++) {
            long delay = backoff.nextDelayMillis();
            assertTrue(delay >= ReconnectBackoff.INITIAL_DELAY_MILLIS);
            assertTrue(delay <= ReconnectBackoff.MAX_DELAY_MILLIS * 1.2);
            if (i < 5) {
                assertTrue(delay > previous);
            }
            previous = delay;
        }
        backoff.reset();
        assertTrue(backoff.nextDelayMillis() < ReconnectBackoff.INITIAL_DELAY_MILLIS * 1.2 + 1);
        backoff.escalate();
        assertTrue(backoff.nextDelayMillis() >= ReconnectBackoff.MAX_DELAY_MILLIS);
        assertFalse(backoff.nextDelayMillis() > ReconnectBackoff.MAX_DELAY_MILLIS * 1.2);
    }

    private static JsonObject find(List<OutgoingMessage> messages, String topic) {
        for (OutgoingMessage message : messages) {
            if (message.topic.equals(topic)) {
                return JsonParser.parseString(message.payload).getAsJsonObject();
            }
        }
        throw new AssertionError("missing " + topic);
    }
}
