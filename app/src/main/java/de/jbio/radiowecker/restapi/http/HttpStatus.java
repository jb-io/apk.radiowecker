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

/**
 * HTTP status codes used by the embedded server.
 */
public final class HttpStatus {

    public static final int CONTINUE = 100;
    public static final int OK = 200;
    public static final int CREATED = 201;
    public static final int ACCEPTED = 202;
    public static final int NO_CONTENT = 204;
    public static final int BAD_REQUEST = 400;
    public static final int FORBIDDEN = 403;
    public static final int NOT_FOUND = 404;
    public static final int METHOD_NOT_ALLOWED = 405;
    public static final int REQUEST_TIMEOUT = 408;
    public static final int CONFLICT = 409;
    public static final int LENGTH_REQUIRED = 411;
    public static final int PAYLOAD_TOO_LARGE = 413;
    public static final int URI_TOO_LONG = 414;
    public static final int UNSUPPORTED_MEDIA_TYPE = 415;
    public static final int EXPECTATION_FAILED = 417;
    public static final int HEADERS_TOO_LARGE = 431;
    public static final int INTERNAL_SERVER_ERROR = 500;
    public static final int NOT_IMPLEMENTED = 501;
    public static final int SERVICE_UNAVAILABLE = 503;
    public static final int VERSION_NOT_SUPPORTED = 505;

    private HttpStatus() {
    }

    @NonNull
    public static String reasonPhrase(int status) {
        switch (status) {
            case CONTINUE:
                return "Continue";
            case OK:
                return "OK";
            case CREATED:
                return "Created";
            case ACCEPTED:
                return "Accepted";
            case NO_CONTENT:
                return "No Content";
            case BAD_REQUEST:
                return "Bad Request";
            case FORBIDDEN:
                return "Forbidden";
            case NOT_FOUND:
                return "Not Found";
            case METHOD_NOT_ALLOWED:
                return "Method Not Allowed";
            case REQUEST_TIMEOUT:
                return "Request Timeout";
            case CONFLICT:
                return "Conflict";
            case LENGTH_REQUIRED:
                return "Length Required";
            case PAYLOAD_TOO_LARGE:
                return "Payload Too Large";
            case URI_TOO_LONG:
                return "URI Too Long";
            case UNSUPPORTED_MEDIA_TYPE:
                return "Unsupported Media Type";
            case EXPECTATION_FAILED:
                return "Expectation Failed";
            case HEADERS_TOO_LARGE:
                return "Request Header Fields Too Large";
            case INTERNAL_SERVER_ERROR:
                return "Internal Server Error";
            case NOT_IMPLEMENTED:
                return "Not Implemented";
            case SERVICE_UNAVAILABLE:
                return "Service Unavailable";
            case VERSION_NOT_SUPPORTED:
                return "HTTP Version Not Supported";
            default:
                return "Unknown";
        }
    }
}
