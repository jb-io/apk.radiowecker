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
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MqttConfigTest {

    private static MqttConfig.Builder valid() {
        return new MqttConfig.Builder()
                .setEnabled(true)
                .setHost("broker.local")
                .setPort(1883)
                .setClientId("radiowecker-pixel-abc123")
                .setBaseTopic("radiowecker/pixel");
    }

    @Test
    public void parsePort() {
        assertEquals(1883, MqttConfig.parsePort("1883"));
        assertEquals(1, MqttConfig.parsePort(" 1 "));
        assertEquals(65535, MqttConfig.parsePort("65535"));
        assertEquals(-1, MqttConfig.parsePort("0"));
        assertEquals(-1, MqttConfig.parsePort("65536"));
        assertEquals(-1, MqttConfig.parsePort("-1"));
        assertEquals(-1, MqttConfig.parsePort("abc"));
        assertEquals(-1, MqttConfig.parsePort(""));
        assertEquals(-1, MqttConfig.parsePort(null));
    }

    @Test
    public void parseInterval() {
        assertEquals(0, MqttConfig.parseInterval("0"));
        assertEquals(30, MqttConfig.parseInterval("30"));
        assertEquals(300, MqttConfig.parseInterval("300"));
        assertEquals(86400, MqttConfig.parseInterval("86400"));
        assertEquals(-1, MqttConfig.parseInterval("29"));
        assertEquals(-1, MqttConfig.parseInterval("86401"));
        assertEquals(-1, MqttConfig.parseInterval("5m"));
        assertEquals(-1, MqttConfig.parseInterval(null));
    }

    @Test
    public void parsePercent() {
        assertEquals(0, MqttConfig.parsePercent("0"));
        assertEquals(100, MqttConfig.parsePercent("100"));
        assertEquals(-1, MqttConfig.parsePercent("101"));
        assertEquals(-1, MqttConfig.parsePercent("x"));
    }

    @Test
    public void hostValidation() {
        assertTrue(MqttConfig.isValidHost("192.168.1.10"));
        assertTrue(MqttConfig.isValidHost("broker.example.com"));
        assertTrue(MqttConfig.isValidHost("nas"));
        assertTrue(MqttConfig.isValidHost("[fe80::1]"));
        assertTrue(MqttConfig.isValidHost("fd00::1"));
        assertFalse(MqttConfig.isValidHost(""));
        assertFalse(MqttConfig.isValidHost(null));
        assertFalse(MqttConfig.isValidHost("tcp://broker"));
        assertFalse(MqttConfig.isValidHost("my broker"));
    }

    @Test
    public void topicValidation() {
        assertTrue(MqttConfig.isValidTopic("radiowecker/kitchen"));
        assertTrue(MqttConfig.isValidTopic("homeassistant"));
        assertFalse(MqttConfig.isValidTopic(""));
        assertFalse(MqttConfig.isValidTopic("/radiowecker"));
        assertFalse(MqttConfig.isValidTopic("radiowecker/"));
        assertFalse(MqttConfig.isValidTopic("a//b"));
        assertFalse(MqttConfig.isValidTopic("radiowecker/+"));
        assertFalse(MqttConfig.isValidTopic("radiowecker/#"));
        assertFalse(MqttConfig.isValidTopic("$SYS/radiowecker"));
    }

    @Test
    public void clientIdValidation() {
        assertTrue(MqttConfig.isValidClientId("radiowecker-1"));
        assertFalse(MqttConfig.isValidClientId(""));
        assertFalse(MqttConfig.isValidClientId("with space"));
        assertFalse(MqttConfig.isValidClientId("radiowecker+1"));
        assertFalse(MqttConfig.isValidClientId("radiowecker#1"));
        assertFalse(MqttConfig.isValidClientId(new String(new char[65]).replace('\0', 'a')));
    }

    @Test
    public void defaults() {
        assertEquals("pixel-7-pro", MqttConfig.deviceName("Pixel 7 Pro"));
        assertEquals("sm-t510", MqttConfig.deviceName("SM-T510"));
        assertEquals("android", MqttConfig.deviceName("***"));
        assertEquals("android", MqttConfig.deviceName(null));
        assertEquals("radiowecker/pixel-7", MqttConfig.defaultBaseTopic("Pixel 7"));
        assertEquals("radiowecker-pixel-7-a1b2c3",
                MqttConfig.defaultClientId("Pixel 7", "a1b2c3"));
    }

    @Test
    public void findProblem() {
        assertNull(valid().build().findProblem());
        assertEquals(MqttConfig.Problem.HOST, valid().setHost("").build().findProblem());
        assertEquals(MqttConfig.Problem.PORT, valid().setPort(0).build().findProblem());
        assertEquals(MqttConfig.Problem.CLIENT_ID,
                valid().setClientId("").build().findProblem());
        assertEquals(MqttConfig.Problem.BASE_TOPIC,
                valid().setBaseTopic("a/#").build().findProblem());
        assertEquals(MqttConfig.Problem.DISCOVERY_PREFIX,
                valid().setDiscovery(true, "").build().findProblem());
        assertNull(valid().setDiscovery(false, "").build().findProblem());
        assertEquals(MqttConfig.Problem.CHARGE_LIMITS,
                valid().setChargeLimits(80, 20).build().findProblem());
    }

    @Test
    public void connectionChanges() {
        MqttConfig base = valid().build();
        assertTrue(base.hasSameConnection(valid().setIntervalSeconds(60).build()));
        assertTrue(base.hasSameConnection(valid().setDiscovery(false, "ha").build()));
        assertFalse(base.hasSameConnection(valid().setHost("other").build()));
        assertFalse(base.hasSameConnection(valid().setTls(true).build()));
        assertFalse(base.hasSameConnection(valid().setCredentials("u", "p").build()));
        assertFalse(base.hasSameConnection(valid().setBaseTopic("x").build()));
        assertEquals(base, valid().build());
        assertNotEquals(base, valid().setIntervalSeconds(60).build());
    }
}
