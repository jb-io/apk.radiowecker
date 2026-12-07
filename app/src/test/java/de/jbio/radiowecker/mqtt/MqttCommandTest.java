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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

public class MqttCommandTest {

    private static MqttCommand parse(String name, String payload) {
        return MqttCommand.parse(name, payload.getBytes(StandardCharsets.UTF_8));
    }

    private static String body(MqttCommand command) {
        return new String(command.getBody(), StandardCharsets.UTF_8);
    }

    @Test
    public void topics() {
        MqttTopics topics = new MqttTopics("radiowecker/kitchen");
        assertEquals("radiowecker/kitchen/availability", topics.availability());
        assertEquals("radiowecker/kitchen/state", topics.state());
        assertEquals("radiowecker/kitchen/charge_limits/lower",
                topics.field("charge_limits/lower"));
        assertEquals("radiowecker/kitchen/alarms", topics.alarms());
        assertEquals("radiowecker/kitchen/alarms/7", topics.alarm(7));
        assertEquals("radiowecker/kitchen/event", topics.event());
        assertEquals("radiowecker/kitchen/cmd/#", topics.commandFilter());
        assertEquals("radiowecker/kitchen/cmd_result", topics.commandResult());
        assertEquals("alarms/7/set", topics.commandName("radiowecker/kitchen/cmd/alarms/7/set"));
        assertNull(topics.commandName("radiowecker/kitchen/cmd/"));
        assertNull(topics.commandName("radiowecker/kitchen/cmd_result"));
        assertNull(topics.commandName("radiowecker/other/cmd/refresh"));
    }

    @Test
    public void alarmCommands() {
        MqttCommand create = parse("alarms/create", "{\"time\":\"07:00\"}");
        assertEquals(MqttCommand.Type.API, create.type);
        assertEquals("POST", create.method);
        assertEquals("/api/v1/alarms", create.path);
        assertEquals("{\"time\":\"07:00\"}", body(create));

        MqttCommand set = parse("alarms/12/set", "{\"hour\":6}");
        assertEquals("PATCH", set.method);
        assertEquals("/api/v1/alarms/12", set.path);
        assertEquals("{\"hour\":6}", body(set));

        MqttCommand delete = parse("alarms/12/delete", "");
        assertEquals("DELETE", delete.method);
        assertEquals("/api/v1/alarms/12", delete.path);
        assertEquals(0, delete.getBody().length);
    }

    @Test
    public void switchPayloads() {
        assertEquals("{\"enabled\":true}", body(parse("alarms/1/set", "ON")));
        assertEquals("{\"enabled\":true}", body(parse("alarms/1/set", " true\n")));
        assertEquals("{\"enabled\":false}", body(parse("alarms/1/set", "off")));
        assertEquals("{\"enabled\":false}", body(parse("alarms/1/set", "0")));
    }

    @Test
    public void activeAlarmCommands() {
        MqttCommand stop = parse("alarm/stop", "PRESS");
        assertEquals("POST", stop.method);
        assertEquals("/api/v1/alarms/active/stop", stop.path);
        assertEquals("{}", body(stop));
        assertEquals("/api/v1/alarms/active/snooze", parse("alarm/snooze", "").path);
        assertEquals(MqttCommand.Type.REFRESH, parse("refresh", "").type);
    }

    @Test
    public void invalidCommands() {
        assertInvalid("unknown", "unknown command");
        assertInvalid("alarm/ring", "unknown command");
        assertInvalid("alarms/1/rename", "unknown command");
        assertInvalid("alarms/abc/set", "invalid alarm id");
        assertInvalid("alarms//set", "invalid alarm id");
        assertInvalid("alarms/1234567890123456789/set", "invalid alarm id");
        assertInvalid("alarms/1/set/x", "unknown command");
        assertInvalid("refresh/now", "unknown command");
        byte[] large = new byte[MqttCommand.MAX_PAYLOAD_BYTES + 1];
        MqttCommand command = MqttCommand.parse("alarms/create", large);
        assertEquals(MqttCommand.Type.INVALID, command.type);
        assertEquals("payload too large", command.error);
        assertArrayEquals(new byte[0], command.getBody());
    }

    private static void assertInvalid(String name, String error) {
        MqttCommand command = parse(name, "");
        assertEquals(name, MqttCommand.Type.INVALID, command.type);
        assertEquals(name, error, command.error);
        assertNull(command.method);
    }
}
