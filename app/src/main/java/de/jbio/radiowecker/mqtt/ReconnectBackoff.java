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

import androidx.annotation.NonNull;

import java.util.Random;

/**
 * Exponential reconnect delay with jitter: 2 s, 4 s, 8 s, ... up to 5 minutes. Plain Java,
 * not thread-safe.
 */
public final class ReconnectBackoff {

    static final long INITIAL_DELAY_MILLIS = 2_000;
    static final long MAX_DELAY_MILLIS = 5 * 60_000;

    private final Random random;
    private long delayMillis = INITIAL_DELAY_MILLIS;

    public ReconnectBackoff(@NonNull Random random) {
        this.random = random;
    }

    /**
     * @return the delay before the next attempt (base delay plus up to 20 % jitter so that
     * several devices do not reconnect at the same time) and doubles the base delay.
     */
    public long nextDelayMillis() {
        long base = delayMillis;
        delayMillis = Math.min(delayMillis * 2, MAX_DELAY_MILLIS);
        long jitter = (long) (random.nextDouble() * base * 0.2);
        return base + jitter;
    }

    /**
     * Continues with the maximum delay, e.g. after the broker rejected the credentials.
     */
    public void escalate() {
        delayMillis = MAX_DELAY_MILLIS;
    }

    public void reset() {
        delayMillis = INITIAL_DELAY_MILLIS;
    }
}
