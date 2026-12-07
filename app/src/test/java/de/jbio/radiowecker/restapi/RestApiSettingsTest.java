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

package de.jbio.radiowecker.restapi;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class RestApiSettingsTest {

    @Test
    public void parsesValidPorts() {
        assertEquals(8080, RestApiSettings.parsePort("8080"));
        assertEquals(1024, RestApiSettings.parsePort(" 1024 "));
        assertEquals(65535, RestApiSettings.parsePort("65535"));
    }

    @Test
    public void rejectsInvalidPorts() {
        assertEquals(-1, RestApiSettings.parsePort(null));
        assertEquals(-1, RestApiSettings.parsePort(""));
        assertEquals(-1, RestApiSettings.parsePort("80"));
        assertEquals(-1, RestApiSettings.parsePort("1023"));
        assertEquals(-1, RestApiSettings.parsePort("65536"));
        assertEquals(-1, RestApiSettings.parsePort("-8080"));
        assertEquals(-1, RestApiSettings.parsePort("80a"));
        assertEquals(-1, RestApiSettings.parsePort("99999999999"));
    }

    @Test
    public void buildsUrls() {
        assertEquals(
                Arrays.asList("http://192.168.1.5:8080/api/v1", "http://[fd00::1]:8080/api/v1"),
                NetworkAddresses.buildUrls(Arrays.asList("192.168.1.5", "fd00::1"), 8080));
        assertEquals(Collections.emptyList(),
                NetworkAddresses.buildUrls(Collections.emptyList(), 8080));
    }
}
