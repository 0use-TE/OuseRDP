package com.undatech.opaque;

import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/** Only adjacent, unsent hover moves from the same session may replace each other. */
public final class RdpInputQueue {
    private final Executor executor;
    private Move pending;

    public RdpInputQueue(Executor executor) { this.executor = executor; }

    public synchronized void enqueue(Object session, boolean hover, Runnable task) {
        if (hover && pending != null && pending.session == session) {
            pending.task = task;
            return;
        }
        pending = hover ? new Move(session, task) : null;
        try {
            executor.execute(hover ? pending : task);
        } catch (RejectedExecutionException closing) {
            pending = null;
        }
    }

    private final class Move implements Runnable {
        final Object session;
        Runnable task;
        Move(Object session, Runnable task) { this.session = session; this.task = task; }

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
