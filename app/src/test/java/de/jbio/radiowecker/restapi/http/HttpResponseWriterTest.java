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

package de.jbio.radiowecker.restapi.http;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

public class HttpResponseWriterTest {

    @Test
    public void writesJsonResponse() {
        HttpResponse response = HttpResponse.error(404, "Alarm \"x\" not found")
                .withHeader("Allow", "GET");
        String raw = new String(HttpResponseWriter.toBytes(response), StandardCharsets.UTF_8);
        String body = "{\"error\":\"Alarm \\\"x\\\" not found\"}";
        assertTrue(raw.startsWith("HTTP/1.1 404 Not Found\r\n"));
        assertTrue(raw.contains("Content-Type: application/json; charset=utf-8\r\n"));
        assertTrue(raw.contains("Content-Length: " + body.length() + "\r\n"));
        assertTrue(raw.contains("Connection: close\r\n"));
        assertTrue(raw.contains("Allow: GET\r\n"));
        assertTrue(raw.endsWith("\r\n\r\n" + body));
    }

    @Test
    public void countsBytesNotCharacters() {
        HttpResponse response = HttpResponse.error(400, "äöü");
        String raw = new String(HttpResponseWriter.toBytes(response), StandardCharsets.UTF_8);
        int bytes = "{\"error\":\"äöü\"}".getBytes(StandardCharsets.UTF_8).length;
        assertTrue(raw.contains("Content-Length: " + bytes + "\r\n"));
    }

    @Test
    public void noContentHasNoBody() {
        String raw = new String(HttpResponseWriter.toBytes(HttpResponse.noContent()),
                StandardCharsets.UTF_8);
        assertTrue(raw.startsWith("HTTP/1.1 204 No Content\r\n"));
        assertFalse(raw.contains("Content-Length"));
        assertFalse(raw.contains("\r\nContent-Type:"));
        assertTrue(raw.endsWith("\r\n\r\n"));
    }

    @Test
    public void unknownStatusHasReasonPhrase() {
        assertEquals("Unknown", HttpStatus.reasonPhrase(299));
        assertEquals("Payload Too Large", HttpStatus.reasonPhrase(413));
    }
}
