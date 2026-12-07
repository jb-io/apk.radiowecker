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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

public class AlarmEventDispatcherTest {

    private static final Executor DIRECT = Runnable::run;

    private static AlarmEvent event(AlarmEvent.Type type) {
        return AlarmEvent.builder(type, 1000L).build();
    }

    @Test
    public void deliversEventsToAllSinks() {
        AlarmEventDispatcher dispatcher = new AlarmEventDispatcher(DIRECT);
        List<AlarmEvent> first = new ArrayList<>();
        List<AlarmEvent> second = new ArrayList<>();
        dispatcher.addSink(first::add);
        dispatcher.addSink(second::add);

        AlarmEvent event = event(AlarmEvent.Type.ALARM_STARTED);
        dispatcher.dispatch(event);

        assertEquals(1, first.size());
        assertSame(event, first.get(0));
        assertEquals(1, second.size());
    }

    @Test
    public void failingSinkDoesNotAffectOtherSinks() {
        AlarmEventDispatcher dispatcher = new AlarmEventDispatcher(DIRECT);
        List<AlarmEvent> received = new ArrayList<>();
        dispatcher.addSink(event -> {
            throw new IllegalStateException("boom");
        });
        dispatcher.addSink(received::add);

        dispatcher.dispatch(event(AlarmEvent.Type.ALARM_STOPPED));

        assertEquals(1, received.size());
    }

    @Test
    public void failingEventFactoryIsCaught() {
        AlarmEventDispatcher dispatcher = new AlarmEventDispatcher(DIRECT);
        List<AlarmEvent> received = new ArrayList<>();
        dispatcher.addSink(received::add);

        dispatcher.dispatchLazily(() -> {
            throw new IllegalStateException("boom");
        });
        dispatcher.dispatchLazily(() -> null);

        assertTrue(received.isEmpty());
    }

    @Test
    public void lazyFactoryIsNotExecutedWithoutSinks() {
        AlarmEventDispatcher dispatcher = new AlarmEventDispatcher(DIRECT);
        boolean[] called = {false};

        dispatcher.dispatchLazily(() -> {
            called[0] = true;
            return event(AlarmEvent.Type.ALARM_CHANGED);
        });

        assertFalse(called[0]);
        assertFalse(dispatcher.hasSinks());
    }

    @Test
    public void lazyFactoryRunsOnExecutor() {
        List<Runnable> queued = new ArrayList<>();
        AlarmEventDispatcher dispatcher = new AlarmEventDispatcher(queued::add);
        List<AlarmEvent> received = new ArrayList<>();
        dispatcher.addSink(received::add);

        dispatcher.dispatch(event(AlarmEvent.Type.ALARM_SNOOZED));
        assertTrue(received.isEmpty());

        queued.get(0).run();
        assertEquals(1, received.size());
    }

    @Test
    public void rejectedExecutionIsCaught() {
        AlarmEventDispatcher dispatcher = new AlarmEventDispatcher(command -> {
            throw new java.util.concurrent.RejectedExecutionException("full");
        });
        dispatcher.addSink(event -> { });

        dispatcher.dispatch(event(AlarmEvent.Type.ALARM_EXPIRED));
    }

    @Test
    public void sinksAreAddedOnceAndCanBeRemoved() {
        AlarmEventDispatcher dispatcher = new AlarmEventDispatcher(DIRECT);
        List<AlarmEvent> received = new ArrayList<>();
        AlarmEventSink sink = received::add;
        dispatcher.addSink(sink);
        dispatcher.addSink(sink);

        dispatcher.dispatch(event(AlarmEvent.Type.ALARM_STARTED));
        assertEquals(1, received.size());

        dispatcher.removeSink(sink);
        dispatcher.dispatch(event(AlarmEvent.Type.ALARM_STARTED));
        assertEquals(1, received.size());
    }
}
