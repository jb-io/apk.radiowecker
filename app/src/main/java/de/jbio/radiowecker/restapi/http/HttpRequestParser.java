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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Minimal, strict parser for a single HTTP/1.x request (no keep-alive, no chunked bodies).
 * <p>
 * All limits are enforced while reading, so a client can never make the server buffer more
 * than {@code maxRequestBytes}. Malformed input results in an {@link HttpException} carrying
 * the status code to answer with.
 */
public final class HttpRequestParser {

    public static final int DEFAULT_MAX_HEADER_BYTES = 16 * 1024;
    public static final int DEFAULT_MAX_REQUEST_BYTES = 64 * 1024;
    static final int MAX_TARGET_LENGTH = 2048;
    static final int MAX_HEADER_COUNT = 64;
    private static final int MAX_METHOD_LENGTH = 16;
    private static final int MAX_LEADING_EMPTY_LINES = 4;
    private static final String TOKEN_CHARS = "!#$%&'*+-.^_`|~";

    /**
     * Called when the client sent "Expect: 100-continue" and the request is acceptable.
     */
    public interface ContinueHandler {
        void sendContinue() throws IOException;
    }

    private final int maxHeaderBytes;
    private final int maxRequestBytes;

    public HttpRequestParser() {
        this(DEFAULT_MAX_HEADER_BYTES, DEFAULT_MAX_REQUEST_BYTES);
    }

    public HttpRequestParser(int maxHeaderBytes, int maxRequestBytes) {
        this.maxHeaderBytes = maxHeaderBytes;
        this.maxRequestBytes = maxRequestBytes;
    }

    /**
     * @return the request or null if the client closed the connection without sending data.
     */
    @Nullable
    public HttpRequest parse(@NonNull InputStream in, @Nullable ContinueHandler continueHandler)
            throws IOException, HttpException {
        LineReader reader = new LineReader(in, maxHeaderBytes);
        String requestLine = readRequestLine(reader);
        if (requestLine == null) return null;

        String[] parts = requestLine.split(" ", -1);
        if (parts.length != 3) {
            throw new HttpException(HttpStatus.BAD_REQUEST, "Malformed request line");
        }
        String method = parseMethod(parts[0]);
        String target = parseTarget(parts[1]);
        boolean http11 = parseVersion(parts[2]);

        Map<String, String> headers = readHeaders(reader);
        if (http11 && !headers.containsKey("host")) {
            throw new HttpException(HttpStatus.BAD_REQUEST, "Missing Host header");
        }
        if (headers.containsKey("transfer-encoding")) {
            throw new HttpException(
                    HttpStatus.NOT_IMPLEMENTED, "Transfer-Encoding is not supported"
            );
        }
        long contentLength = parseContentLength(headers.get("content-length"));
        if (contentLength > maxRequestBytes - reader.consumed) {
            throw new HttpException(HttpStatus.PAYLOAD_TOO_LARGE, "Request too large");
        }
        handleExpect(headers.get("expect"), contentLength, continueHandler);
        byte[] body = readBody(in, (int) contentLength);

        int queryStart = target.indexOf('?');
        String path = (queryStart >= 0) ? target.substring(0, queryStart) : target;
        String query = (queryStart >= 0) ? target.substring(queryStart + 1) : null;
        return new HttpRequest(method, path, query, headers, body);
    }

    @Nullable
    private static String readRequestLine(LineReader reader) throws IOException, HttpException {
        for (int i = 0; i <= MAX_LEADING_EMPTY_LINES; i++) {
            String line = reader.readLine(i == 0);
            if (line == null) return null;
            if (!line.isEmpty()) return line;
        }
        throw new HttpException(HttpStatus.BAD_REQUEST, "Missing request line");
    }

    private static String parseMethod(String method) throws HttpException {
        if (method.isEmpty() || method.length() > MAX_METHOD_LENGTH) {
            throw new HttpException(HttpStatus.BAD_REQUEST, "Invalid method");
        }
        for (int i = 0; i < method.length(); i++) {
            char c = method.charAt(i);
            if (c < 'A' || c > 'Z') {
                throw new HttpException(HttpStatus.BAD_REQUEST, "Invalid method");
            }
        }
        return method;
    }

    private static String parseTarget(String target) throws HttpException {
        if (target.length() > MAX_TARGET_LENGTH) {
            throw new HttpException(HttpStatus.URI_TOO_LONG, "Request target too long");
        }
        if (!target.startsWith("/")) {
            throw new HttpException(HttpStatus.BAD_REQUEST, "Invalid request target");
        }
        for (int i = 0; i < target.length(); i++) {
            char c = target.charAt(i);
            if (c <= 0x20 || c >= 0x7f || c == '#') {
                throw new HttpException(HttpStatus.BAD_REQUEST, "Invalid request target");
            }
        }
        return target;
    }

    /**
     * @return true for HTTP/1.1, false for HTTP/1.0.
     */
    private static boolean parseVersion(String version) throws HttpException {
        if ("HTTP/1.1".equals(version)) return true;
        if ("HTTP/1.0".equals(version)) return false;
        if (version.matches("HTTP/\\d(\\.\\d)?")) {
            throw new HttpException(
                    HttpStatus.VERSION_NOT_SUPPORTED, "HTTP version not supported"
            );
        }
        throw new HttpException(HttpStatus.BAD_REQUEST, "Invalid HTTP version");
    }

    private static Map<String, String> readHeaders(LineReader reader)
            throws IOException, HttpException {
        Map<String, String> headers = new LinkedHashMap<>();
        int count = 0;
        while (true) {
            String line = reader.readLine(false);
            if (line == null) {
                throw new HttpException(HttpStatus.BAD_REQUEST, "Unexpected end of headers");
            }
            if (line.isEmpty()) return headers;
            if (++count > MAX_HEADER_COUNT) {
                throw new HttpException(HttpStatus.HEADERS_TOO_LARGE, "Too many headers");
            }
            addHeader(headers, line);
        }
    }

    private static void addHeader(Map<String, String> headers, String line)
            throws HttpException {
        int colon = line.indexOf(':');
        if (colon <= 0) {
            throw new HttpException(HttpStatus.BAD_REQUEST, "Malformed header");
        }
        String name = line.substring(0, colon);
        if (!isToken(name)) {
            throw new HttpException(HttpStatus.BAD_REQUEST, "Malformed header");
        }
        String value = line.substring(colon + 1).trim();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if ((c < 0x20 && c != '\t') || c == 0x7f) {
                throw new HttpException(HttpStatus.BAD_REQUEST, "Malformed header");
            }
        }
        name = name.toLowerCase(Locale.ROOT);
        String previous = headers.get(name);
        if ("content-length".equals(name) && previous != null && !previous.equals(value)) {
            throw new HttpException(HttpStatus.BAD_REQUEST, "Conflicting Content-Length");
        }
        if ("host".equals(name) && previous != null) {
            throw new HttpException(HttpStatus.BAD_REQUEST, "Duplicate Host header");
        }
        headers.put(name, value);
    }

    private static boolean isToken(String s) {
        if (s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean valid = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || TOKEN_CHARS.indexOf(c) >= 0;
            if (!valid) return false;
        }
        return true;
    }

    private static long parseContentLength(@Nullable String value) throws HttpException {
        if (value == null) return 0L;
        if (value.isEmpty() || value.length() > 10) {
            throw new HttpException(HttpStatus.BAD_REQUEST, "Invalid Content-Length");
        }
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) < '0' || value.charAt(i) > '9') {
                throw new HttpException(HttpStatus.BAD_REQUEST, "Invalid Content-Length");
            }
        }
        return Long.parseLong(value);
    }

    private static void handleExpect(@Nullable String expect, long contentLength,
                                     @Nullable ContinueHandler continueHandler)
            throws IOException, HttpException {
        if (expect == null) return;
        if (!"100-continue".equalsIgnoreCase(expect)) {
            throw new HttpException(HttpStatus.EXPECTATION_FAILED, "Unsupported expectation");
        }
        if (contentLength > 0 && continueHandler != null) {
            continueHandler.sendContinue();
        }
    }

    private static byte[] readBody(InputStream in, int length)
            throws IOException, HttpException {
        byte[] body = new byte[length];
        int offset = 0;
        while (offset < length) {
            int read = in.read(body, offset, length - offset);
            if (read < 0) {
                throw new HttpException(HttpStatus.BAD_REQUEST, "Incomplete request body");
            }
            offset += read;
        }
        return body;
    }

    /**
     * Reads CRLF (or LF) terminated ISO-8859-1 lines and counts the consumed bytes.
     */
    private static final class LineReader {
        private final InputStream in;
        private final int limit;
        int consumed = 0;

        LineReader(InputStream in, int limit) {
            this.in = in;
            this.limit = limit;
        }

        /**
         * @param eofAllowed true if EOF before the first byte is a regular end of stream.
         * @return the line without terminator, null on EOF before the first byte.
         */
        @Nullable
        String readLine(boolean eofAllowed) throws IOException, HttpException {
            ByteArrayOutputStream line = new ByteArrayOutputStream();
            while (true) {
                int b = in.read();
                if (b < 0) {
                    if (eofAllowed && consumed == 0) return null;
                    throw new HttpException(HttpStatus.BAD_REQUEST, "Unexpected end of request");
                }
                if (++consumed > limit) {
                    throw new HttpException(HttpStatus.HEADERS_TOO_LARGE, "Headers too large");
                }
                if (b == '\n') break;
                line.write(b);
            }
            byte[] bytes = line.toByteArray();
            int length = bytes.length;
            if (length > 0 && bytes[length - 1] == '\r') {
                length--;
            }
            return new String(bytes, 0, length, StandardCharsets.ISO_8859_1);
        }
    }
}
