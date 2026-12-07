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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

public class HttpRequestParserTest {

    private final HttpRequestParser parser = new HttpRequestParser(1024, 4096);

    private HttpRequest parse(String raw) throws IOException, HttpException {
        return parser.parse(stream(raw), null);
    }

    private static ByteArrayInputStream stream(String raw) {
        return new ByteArrayInputStream(raw.getBytes(StandardCharsets.UTF_8));
    }

    private void assertStatus(int expected, String raw) throws IOException {
        try {
            parse(raw);
            fail("Expected HTTP " + expected);
        } catch (HttpException e) {
            assertEquals(expected, e.getStatus());
        }
    }

    @Test
    public void parsesGetRequest() throws Exception {
        HttpRequest request = parse(
                "GET /api/v1/alarms?x=1 HTTP/1.1\r\nHost: 192.168.1.2:8080\r\n"
                        + "Accept: application/json\r\n\r\n"
        );
        assertEquals("GET", request.method);
        assertEquals("/api/v1/alarms", request.path);
        assertEquals("x=1", request.query);
        assertEquals("192.168.1.2:8080", request.getHeader("Host"));
        assertEquals("application/json", request.getHeader("ACCEPT"));
        assertFalse(request.hasBody());
    }

    @Test
    public void parsesBody() throws Exception {
        String body = "{\"name\":\"Wecker ä\"}";
        int length = body.getBytes(StandardCharsets.UTF_8).length;
        HttpRequest request = parse(
                "POST /api/v1/alarms HTTP/1.1\r\nHost: x\r\nContent-Length: " + length
                        + "\r\nContent-Type: application/json\r\n\r\n" + body
        );
        assertEquals("POST", request.method);
        assertEquals(body, request.getBodyAsString());
        assertArrayEquals(body.getBytes(StandardCharsets.UTF_8), request.getBody());
    }

    @Test
    public void acceptsBareLineFeedsAndHttp10WithoutHost() throws Exception {
        HttpRequest request = parse("GET / HTTP/1.0\n\n");
        assertEquals("/", request.path);
        assertNull(request.query);
    }

    @Test
    public void ignoresLeadingEmptyLine() throws Exception {
        HttpRequest request = parse("\r\nGET /a HTTP/1.1\r\nHost: x\r\n\r\n");
        assertEquals("/a", request.path);
    }

    @Test
    public void returnsNullOnEmptyStream() throws Exception {
        assertNull(parse(""));
    }

    @Test
    public void rejectsMalformedRequestLines() throws Exception {
        assertStatus(400, "GET\r\n\r\n");
        assertStatus(400, "GET /  HTTP/1.1\r\nHost: x\r\n\r\n");
        assertStatus(400, "get / HTTP/1.1\r\nHost: x\r\n\r\n");
        assertStatus(400, "GET http://x/ HTTP/1.1\r\nHost: x\r\n\r\n");
        assertStatus(400, "GET /a\u0001b HTTP/1.1\r\nHost: x\r\n\r\n");
        assertStatus(400, "GET / FOO/1.1\r\nHost: x\r\n\r\n");
        assertStatus(400, "\u0000\u0001\u0002\r\n\r\n");
    }

    @Test
    public void rejectsUnsupportedVersion() throws Exception {
        assertStatus(505, "GET / HTTP/2.0\r\nHost: x\r\n\r\n");
    }

    @Test
    public void rejectsTooLongTarget() throws Exception {
        StringBuilder path = new StringBuilder("/");
        for (int i = 0; i < HttpRequestParser.MAX_TARGET_LENGTH; i++) {
            path.append('a');
        }
        HttpRequestParser bigParser = new HttpRequestParser(8192, 8192);
        try {
            bigParser.parse(stream("GET " + path + " HTTP/1.1\r\nHost: x\r\n\r\n"), null);
            fail();
        } catch (HttpException e) {
            assertEquals(414, e.getStatus());
        }
    }

    @Test
    public void requiresHostForHttp11() throws Exception {
        assertStatus(400, "GET / HTTP/1.1\r\n\r\n");
        assertStatus(400, "GET / HTTP/1.1\r\nHost: a\r\nHost: b\r\n\r\n");
    }

    @Test
    public void rejectsMalformedHeaders() throws Exception {
        assertStatus(400, "GET / HTTP/1.1\r\nHost: x\r\nNoColon\r\n\r\n");
        assertStatus(400, "GET / HTTP/1.1\r\nHost: x\r\n: value\r\n\r\n");
        assertStatus(400, "GET / HTTP/1.1\r\nHost: x\r\nBad Name: v\r\n\r\n");
        assertStatus(400, "GET / HTTP/1.1\r\nHost: x\r\n folded: v\r\n\r\n");
        assertStatus(400, "GET / HTTP/1.1\r\nHost: x\r\nA: b\u0000c\r\n\r\n");
    }

    @Test
    public void rejectsTruncatedHeaders() throws Exception {
        assertStatus(400, "GET / HTTP/1.1\r\nHost: x\r\n");
        assertStatus(400, "GET / HTTP/1.1");
    }

    @Test
    public void rejectsTooLargeHeaders() throws Exception {
        StringBuilder value = new StringBuilder();
        for (int i = 0; i < 2000; i++) {
            value.append('a');
        }
        assertStatus(431, "GET / HTTP/1.1\r\nHost: x\r\nX: " + value + "\r\n\r\n");
    }

    @Test
    public void rejectsTooManyHeaders() throws Exception {
        StringBuilder headers = new StringBuilder();
        for (int i = 0; i <= HttpRequestParser.MAX_HEADER_COUNT; i++) {
            headers.append("X").append(i).append(": 1\r\n");
        }
        HttpRequestParser bigParser = new HttpRequestParser(8192, 8192);
        try {
            bigParser.parse(stream("GET / HTTP/1.1\r\nHost: x\r\n" + headers + "\r\n"), null);
            fail();
        } catch (HttpException e) {
            assertEquals(431, e.getStatus());
        }
    }

    @Test
    public void validatesContentLength() throws Exception {
        assertStatus(400, "POST / HTTP/1.1\r\nHost: x\r\nContent-Length: -1\r\n\r\n");
        assertStatus(400, "POST / HTTP/1.1\r\nHost: x\r\nContent-Length: abc\r\n\r\n");
        assertStatus(400, "POST / HTTP/1.1\r\nHost: x\r\nContent-Length: 99999999999\r\n\r\n");
        assertStatus(400,
                "POST / HTTP/1.1\r\nHost: x\r\nContent-Length: 1\r\nContent-Length: 2\r\n\r\nab");
        assertStatus(413, "POST / HTTP/1.1\r\nHost: x\r\nContent-Length: 5000\r\n\r\n");
    }

    @Test
    public void acceptsRepeatedIdenticalContentLength() throws Exception {
        HttpRequest request = parse(
                "POST / HTTP/1.1\r\nHost: x\r\nContent-Length: 2\r\nContent-Length: 2\r\n\r\nab");
        assertEquals("ab", request.getBodyAsString());
    }

    @Test
    public void rejectsIncompleteBody() throws Exception {
        assertStatus(400, "POST / HTTP/1.1\r\nHost: x\r\nContent-Length: 10\r\n\r\nabc");
    }

    @Test
    public void rejectsTransferEncoding() throws Exception {
        assertStatus(501,
                "POST / HTTP/1.1\r\nHost: x\r\nTransfer-Encoding: chunked\r\n\r\n0\r\n\r\n");
    }

    @Test
    public void handlesExpectContinue() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        HttpRequest request = parser.parse(stream(
                "PUT / HTTP/1.1\r\nHost: x\r\nExpect: 100-continue\r\nContent-Length: 2\r\n\r\n{}"
        ), calls::incrementAndGet);
        assertEquals(1, calls.get());
        assertEquals("{}", request.getBodyAsString());
    }

    @Test
    public void doesNotSendContinueForTooLargeBody() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        try {
            parser.parse(stream("PUT / HTTP/1.1\r\nHost: x\r\nExpect: 100-continue\r\n"
                    + "Content-Length: 100000\r\n\r\n"), calls::incrementAndGet);
            fail();
        } catch (HttpException e) {
            assertEquals(413, e.getStatus());
        }
        assertEquals(0, calls.get());
    }

    @Test
    public void rejectsUnknownExpectation() throws Exception {
        assertStatus(417, "GET / HTTP/1.1\r\nHost: x\r\nExpect: something\r\n\r\n");
    }

    @Test
    public void totalLimitIncludesHeaders() throws Exception {
        HttpRequestParser smallParser = new HttpRequestParser(1024, 100);
        String head = "POST / HTTP/1.1\r\nHost: x\r\nContent-Length: 60\r\n\r\n";
        assertTrue(head.length() > 40);
        try {
            smallParser.parse(stream(head + "x"), null);
            fail();
        } catch (HttpException e) {
            assertEquals(413, e.getStatus());
        }
    }
}
