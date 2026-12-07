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
 * Signals that a request cannot be processed. The message is sent to the client, thus it
 * must not contain internal details.
 */
public class HttpException extends Exception {

    private final int status;

    public HttpException(int status, @NonNull String message) {
        super(message);
        this.status = status;
    }

    public int getStatus() {
        return status;
    }

    @NonNull
    public HttpResponse toResponse() {
        String message = getMessage();
        return HttpResponse.error(status, message != null ? message : "");
    }
}
