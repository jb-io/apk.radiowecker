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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonObject;

import org.junit.After;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

public class HttpServerTest {

    private HttpServer server;
    private volatile boolean clientAllowed = true;
    private volatile boolean hostAllowed = true;

    private final HttpServer.AccessPolicy policy = new HttpServer.AccessPolicy() {
        @Override
        public boolean isClientAllowed(@NonNull InetAddress address) {
            return clientAllowed;
        }

        @Override
        public boolean isHostAllowed(@Nullable String host) {
            return hostAllowed;
        }
    };

    private final HttpHandler handler = request -> {
        if ("/crash".equals(request.path)) {
            throw new IllegalStateException("boom");
        }
        if ("/missing".equals(request.path)) {
            throw new HttpException(HttpStatus.NOT_FOUND, "Not found");
        }
        JsonObject json = new JsonObject();
        json.addProperty("path", request.path);
        json.addProperty("body", request.getBodyAsString());
        return HttpResponse.json(HttpStatus.OK, json);
    };

    private void start(int socketTimeoutMillis) throws IOException {
        server = new HttpServer(0, handler, policy, 2, 2, socketTimeoutMillis);
        server.start();
    }

    @After
    public void tearDown() {
        if (server != null) {
            server.stop();
        }
    }

    private String send(String raw) throws IOException {
        return send(raw, true);
    }

    private String send(String raw, boolean closeOutput) throws IOException {
        try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), server.getLocalPort())) {
            socket.setSoTimeout(5000);
            OutputStream out = socket.getOutputStream();
            out.write(raw.getBytes(StandardCharsets.UTF_8));
            out.flush();
            if (closeOutput) {
                socket.shutdownOutput();
            }
            InputStream in = socket.getInputStream();
            ByteArrayOutputStream response = new ByteArrayOutputStream();
            byte[] buffer = new byte[1024];
            int read;
            while ((read = in.read(buffer)) >= 0) {
                response.write(buffer, 0, read);
            }
            return new String(response.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    @Test
    public void servesRequest() throws Exception {
        start(5000);
        assertTrue(server.isRunning());
        String response = send("POST /hello HTTP/1.1\r\nHost: localhost\r\n"
                + "Content-Length: 2\r\n\r\n{}");
        assertTrue(response, response.startsWith("HTTP/1.1 200 OK\r\n"));
        assertTrue(response.endsWith("{\"path\":\"/hello\",\"body\":\"{}\"}"));
    }

    @Test
    public void sendsContinueWhenExpected() throws Exception {
        start(5000);
        String response = send("PUT /x HTTP/1.1\r\nHost: localhost\r\nExpect: 100-continue\r\n"
                + "Content-Length: 2\r\n\r\n{}");
        assertTrue(response, response.startsWith("HTTP/1.1 100 Continue\r\n\r\nHTTP/1.1 200 OK"));
    }

    @Test
    public void rejectsMalformedRequest() throws Exception {
        start(5000);
        assertTrue(send("garbage\r\n\r\n").startsWith("HTTP/1.1 400 Bad Request"));
    }

    @Test
    public void rejectsTooLargeRequest() throws Exception {
        start(5000);
        String response = send("POST / HTTP/1.1\r\nHost: localhost\r\n"
                + "Content-Length: 1000000\r\n\r\n");
        assertTrue(response, response.startsWith("HTTP/1.1 413 Payload Too Large"));
    }

    @Test
    public void mapsExceptionsToErrorResponses() throws Exception {
        start(5000);
        String crash = send("GET /crash HTTP/1.1\r\nHost: localhost\r\n\r\n");
        assertTrue(crash.startsWith("HTTP/1.1 500 Internal Server Error"));
        assertFalse(crash.contains("boom"));
        String missing = send("GET /missing HTTP/1.1\r\nHost: localhost\r\n\r\n");
        assertTrue(missing.startsWith("HTTP/1.1 404 Not Found"));
        assertTrue(missing.endsWith("{\"error\":\"Not found\"}"));
    }

    @Test
    public void appliesAccessPolicy() throws Exception {
        start(5000);
        clientAllowed = false;
        assertTrue(send("GET / HTTP/1.1\r\nHost: localhost\r\n\r\n")
                .startsWith("HTTP/1.1 403 Forbidden"));
        clientAllowed = true;
        hostAllowed = false;
        String response = send("GET / HTTP/1.1\r\nHost: evil.example\r\n\r\n");
        assertTrue(response.startsWith("HTTP/1.1 403 Forbidden"));
        assertTrue(response.contains("Host not allowed"));
    }

    @Test
    public void answersSlowClientsWithTimeout() throws Exception {
        start(200);
        String response = send("GET / HTTP/1.1\r\nHost: localhost\r\n", false);
        assertTrue(response, response.startsWith("HTTP/1.1 408 Request Timeout"));
    }

    @Test
    public void limitsTotalRequestTimeOfTricklingClients() throws Exception {
        server = new HttpServer(0, handler, policy, 2, 2, 500, 1000);
        server.start();
        try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), server.getLocalPort())) {
            socket.setSoTimeout(5000);
            OutputStream out = socket.getOutputStream();
            Thread trickler = new Thread(() -> {
                try {
                    out.write("GET / HTTP/1.1\r\nHost: localhost\r\nX-Slow: ".getBytes(
                            StandardCharsets.ISO_8859_1));
                    for (int i = 0; i < 50; i++) {
                        out.write('a');
                        out.flush();
                        Thread.sleep(100);
                    }
                } catch (IOException | InterruptedException e) {
                    // the server closed the connection
                }
            });
            trickler.setDaemon(true);
            long start = System.currentTimeMillis();
            trickler.start();
            String statusLine = readLine(socket.getInputStream());
            long elapsed = System.currentTimeMillis() - start;
            trickler.interrupt();
            assertEquals("HTTP/1.1 408 Request Timeout", statusLine);
            assertTrue("elapsed " + elapsed, elapsed < 3000);
        }
    }

    private static String readLine(InputStream in) throws IOException {
        StringBuilder line = new StringBuilder();
        int b;
        while ((b = in.read()) >= 0 && b != '\n') {
            if (b != '\r') {
                line.append((char) b);
            }
        }
        return line.toString();
    }

    @Test
    public void stopClosesOpenConnections() throws Exception {
        start(10_000);
        try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), server.getLocalPort())) {
            socket.setSoTimeout(5000);
            socket.getOutputStream().write("GET / HTTP/1.1\r\n".getBytes(
                    StandardCharsets.ISO_8859_1));
            socket.getOutputStream().flush();
            Thread.sleep(200);
            long start = System.currentTimeMillis();
            server.stop();
            int read;
            try {
                read = socket.getInputStream().read();
            } catch (IOException e) {
                read = -1;
            }
            assertEquals(-1, read);
            assertTrue(System.currentTimeMillis() - start < 3000);
        }
    }

    @Test
    public void ignoresClosedConnectionAndKeepsServing() throws Exception {
        start(5000);
        assertEquals("", send(""));
        assertTrue(send("GET / HTTP/1.1\r\nHost: localhost\r\n\r\n").startsWith("HTTP/1.1 200"));
    }

    @Test
    public void stopReleasesPort() throws Exception {
        start(5000);
        int port = server.getLocalPort();
        server.stop();
        assertFalse(server.isRunning());
        HttpServer second = new HttpServer(port, handler, policy);
        try {
            second.start();
            assertEquals(port, second.getLocalPort());
        } finally {
            second.stop();
        }
    }
}
