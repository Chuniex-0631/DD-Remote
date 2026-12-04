// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote.engine;

import java.util.function.Consumer;

/** Ref-counted latest-frame lease store so Image instances close safely after encoding. */
final class FrameLeaseStore<T extends AutoCloseable> implements AutoCloseable {
    private final Runnable onDrained;
    private final Consumer<Exception> onCloseFailure;
    private Entry<T> latest;
    private boolean closed;
    private boolean drained;
    private int readers;

    FrameLeaseStore(Runnable onDrained, Consumer<Exception> onCloseFailure) {
        this.onDrained = onDrained;
        this.onCloseFailure = onCloseFailure;
    }

    synchronized void publish(T value) {
        if (closed) {
            closeValue(value);
            return;
        }
        Entry<T> previous = latest;
        latest = new Entry<>(value);
        retire(previous);
    }

    synchronized Lease<T> acquire() {
        if (closed || latest == null) {
            return null;
        }
        latest.readers++;
        readers++;
        return new Lease<>(this, latest);
    }

    /** Claims the newest frame once for streaming, independently of preview readers. */
    synchronized Lease<T> acquireForStream() {
        if (!hasPendingStreamFrame()) return null;
        latest.streamClaimed = true;
        return acquire();
    }

    synchronized boolean hasPendingStreamFrame() {
        return !closed && latest != null && !latest.streamClaimed;
    }

    synchronized boolean hasFrame() {
        return !closed && latest != null;
    }

    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        retire(latest);
        latest = null;
        drain();
    }

    private void retire(Entry<T> entry) {
        if (entry == null) {
            return;
        }
        entry.retired = true;
        if (entry.readers == 0) {
            closeValue(entry.value);
        }
    }

    private synchronized void release(Entry<T> entry) {
        entry.readers--;
        readers--;
        if (entry.retired && entry.readers == 0) {
            closeValue(entry.value);
        }
        drain();
    }

    private void drain() {
        if (closed && readers == 0 && !drained) {
            drained = true;
            onDrained.run();
        }
    }

    private void closeValue(AutoCloseable value) {
        try {
            value.close();
        } catch (Exception error) {
            onCloseFailure.accept(error);
        }
    }

    private static final class Entry<T> {
        final T value;
        int readers;
        boolean retired;
        boolean streamClaimed;

        Entry(T value) {
            this.value = value;
        }
    }

    static final class Lease<T extends AutoCloseable> implements AutoCloseable {
        private final FrameLeaseStore<T> store;
        private Entry<T> entry;

        private Lease(FrameLeaseStore<T> store, Entry<T> entry) {
            this.store = store;
            this.entry = entry;
        }

        T value() {
            return entry.value;
        }

        @Override
        public synchronized void close() {
            if (entry == null) {
                return;
            }
            store.release(entry);
            entry = null;
        }
    }
}
