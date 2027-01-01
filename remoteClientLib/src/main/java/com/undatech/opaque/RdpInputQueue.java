package com.undatech.opaque;

import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/** Only adjacent unsent moves of the same kind and session may replace each other. */
public final class RdpInputQueue {
    private final Executor executor;
    private Move pending;

    public RdpInputQueue(Executor executor) { this.executor = executor; }

    public void enqueue(Object session, boolean hover, Runnable task) {
        enqueue(session, hover ? 1 : 0, task);
    }

    public synchronized void enqueue(Object session, int kind, Runnable task) {
        if (kind != 0 && pending != null && pending.session == session && pending.kind == kind) {
            pending.task = task;
            return;
        }
        pending = kind != 0 ? new Move(session, kind, task) : null;
        try {
            executor.execute(pending != null ? pending : task);
        } catch (RejectedExecutionException closing) {
            pending = null;
        }
    }

    private final class Move implements Runnable {
        final Object session;
        Runnable task;
        final int kind;
        Move(Object session, int kind, Runnable task) {
            this.session = session;
            this.kind = kind;
            this.task = task;
        }

        public void run() {
            Runnable next;
            synchronized (RdpInputQueue.this) {
                if (pending == this) pending = null;
                next = task;
            }
            next.run();
        }
    }
}
