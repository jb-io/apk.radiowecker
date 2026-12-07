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

package de.jbio.radiowecker.alarmevents;

import android.util.Log;

import androidx.annotation.NonNull;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Central fire-and-forget distribution of {@link AlarmEvent}s to registered
 * {@link AlarmEventSink}s.
 * <p>
 * Publishing only enqueues work: events are built and delivered on a single background
 * thread with a bounded queue. Exceptions thrown by event factories or sinks are caught
 * and logged, so publishing can never break or delay the alarm itself.
 */
public final class AlarmEventDispatcher {

    private static final String TAG = AlarmEventDispatcher.class.getSimpleName();
    static final int MAX_QUEUED_EVENTS = 64;

    private static AlarmEventDispatcher instance;

    private final Executor executor;
    private final List<AlarmEventSink> sinks = new CopyOnWriteArrayList<>();

    public AlarmEventDispatcher(@NonNull Executor executor) {
        this.executor = executor;
    }

    @NonNull
    public static synchronized AlarmEventDispatcher getInstance() {
        if (instance == null) {
            instance = new AlarmEventDispatcher(createDefaultExecutor());
        }
        return instance;
    }

    private static Executor createDefaultExecutor() {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
                1, 1, 30, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(MAX_QUEUED_EVENTS),
                runnable -> {
                    Thread thread = new Thread(runnable, "AlarmEventDispatcher");
                    thread.setDaemon(true);
                    return thread;
                },
                new ThreadPoolExecutor.DiscardOldestPolicy()
        );
        // do not keep an idle thread alive all night
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    public void addSink(@NonNull AlarmEventSink sink) {
        if (!sinks.contains(sink)) {
            sinks.add(sink);
        }
    }

    public void removeSink(@NonNull AlarmEventSink sink) {
        sinks.remove(sink);
    }

    public boolean hasSinks() {
        return !sinks.isEmpty();
    }

    public void dispatch(@NonNull AlarmEvent event) {
        dispatchLazily(() -> event);
    }

    /**
     * Enqueues an event whose creation may be expensive (e.g. needs preference access).
     * The factory is executed on the background thread. It may return null to drop the event.
     */
    public void dispatchLazily(@NonNull Supplier<AlarmEvent> eventFactory) {
        if (!hasSinks()) return;
        try {
            executor.execute(() -> deliver(eventFactory));
        } catch (RejectedExecutionException e) {
            Log.w(TAG, "Alarm event dropped", e);
        }
    }

    private void deliver(Supplier<AlarmEvent> eventFactory) {
        AlarmEvent event;
        try {
            event = eventFactory.get();
        } catch (RuntimeException e) {
            Log.e(TAG, "Failed to create alarm event", e);
            return;
        }
        if (event == null) return;
        for (AlarmEventSink sink : sinks) {
            try {
                sink.onAlarmEvent(event);
            } catch (RuntimeException e) {
                Log.e(TAG, "Alarm event sink failed: " + sink.getClass().getSimpleName(), e);
            }
        }
    }
}
