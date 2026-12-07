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

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Serializes an {@link HttpResponse}. Every connection serves exactly one request, so the
 * response always announces "Connection: close".
 */
public final class HttpResponseWriter {

    private static final String CRLF = "\r\n";

    private HttpResponseWriter() {
    }

    public static void write(@NonNull HttpResponse response, @NonNull OutputStream out)
            throws IOException {
        out.write(toBytes(response));
        out.flush();
    }

    @NonNull
    static byte[] toBytes(@NonNull HttpResponse response) {
        byte[] body = response.getBody();
        StringBuilder head = new StringBuilder();
        head.append("HTTP/1.1 ").append(response.status).append(' ')
                .append(HttpStatus.reasonPhrase(response.status)).append(CRLF);
        if (response.hasBody()) {
            head.append("Content-Type: ").append(HttpResponse.CONTENT_TYPE_JSON).append(CRLF);
        }
        if (response.status != HttpStatus.NO_CONTENT) {
            head.append("Content-Length: ").append(body.length).append(CRLF);
        }
        head.append("Cache-Control: no-store").append(CRLF);
        head.append("X-Content-Type-Options: nosniff").append(CRLF);
        head.append("Connection: close").append(CRLF);
        for (Map.Entry<String, String> header : response.getHeaders().entrySet()) {
            head.append(header.getKey()).append(": ").append(header.getValue()).append(CRLF);
        }
        head.append(CRLF);

        byte[] headBytes = head.toString().getBytes(StandardCharsets.ISO_8859_1);
        byte[] result = new byte[headBytes.length + body.length];
        System.arraycopy(headBytes, 0, result, 0, headBytes.length);
        System.arraycopy(body, 0, result, headBytes.length, body.length);
        return result;
    }

    public static void writeContinue(@NonNull OutputStream out) throws IOException {
        String line = "HTTP/1.1 100 Continue" + CRLF + CRLF;
        out.write(line.getBytes(StandardCharsets.ISO_8859_1));
        out.flush();
    }
}
