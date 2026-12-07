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

import java.io.FilterInputStream;
import java.io.IOException;
import java.net.Socket;
import java.net.SocketTimeoutException;

/**
 * Socket input stream with an absolute deadline. The socket read timeout only limits the
 * time between two packets, thus a client that trickles single bytes (slowloris) could
 * otherwise occupy a worker thread for hours.
 */
final class DeadlineInputStream extends FilterInputStream {

    private final Socket socket;
    private final int readTimeoutMillis;
    private volatile long deadlineMillis;

    DeadlineInputStream(@NonNull Socket socket, int readTimeoutMillis, long deadlineMillis)
            throws IOException {
        super(socket.getInputStream());
        this.socket = socket;
        this.readTimeoutMillis = readTimeoutMillis;
        this.deadlineMillis = deadlineMillis;
    }

    /**
     * @return a monotonic time in milliseconds, the time base of all deadlines.
     */
    static long now() {
        return System.nanoTime() / 1_000_000L;
    }

    void setDeadline(long deadlineMillis) {
        this.deadlineMillis = deadlineMillis;
    }

    @Override
    public int read() throws IOException {
        applyTimeout();
        return super.read();
    }

    @Override
    public int read(@NonNull byte[] b, int off, int len) throws IOException {
        applyTimeout();
        return super.read(b, off, len);
    }

    @Override
    public long skip(long n) throws IOException {
        applyTimeout();
        return super.skip(n);
    }

    private void applyTimeout() throws IOException {
        long remaining = deadlineMillis - now();
        if (remaining <= 0) {
            throw new SocketTimeoutException("Connection deadline exceeded");
        }
        socket.setSoTimeout((int) Math.min(readTimeoutMillis, remaining));
    }
}
