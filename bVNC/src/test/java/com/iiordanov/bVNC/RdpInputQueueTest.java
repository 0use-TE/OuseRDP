package com.iiordanov.bVNC;

import com.undatech.opaque.RdpInputQueue;
import java.util.ArrayDeque;
import org.junit.Test;
import static org.junit.Assert.*;

public class RdpInputQueueTest {
    private final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
    private final RdpInputQueue queue = new RdpInputQueue(tasks::add);
    private final StringBuilder sent = new StringBuilder();

    private void drain() { while (!tasks.isEmpty()) tasks.remove().run(); }

    @Test public void burstKeepsOnlyLatestUnsentHover() {
        for (int i = 0; i < 10000; i++) {
            int x = i;
            queue.enqueue(this, true, () -> sent.append(x));
        }
        assertEquals(1, tasks.size());
        drain();
        assertEquals("9999", sent.toString());
    }

    @Test public void orderedEventsAndReconnectSeparateBursts() {
        queue.enqueue(this, true, () -> sent.append("a"));
        queue.enqueue(this, false, () -> sent.append("down"));
        queue.enqueue(this, false, () -> sent.append("drag"));
        queue.enqueue(this, false, () -> sent.append("up"));
        queue.enqueue(this, true, () -> sent.append("b"));
        queue.enqueue(new Object(), true, () -> sent.append("c"));
        drain();
        assertEquals("adowndragupbc", sent.toString());
    }

    @Test public void dragAndHoverNeverReplaceEachOtherOrClicks() {
        queue.enqueue(this, 1, () -> sent.append("hover"));
        queue.enqueue(this, 0, () -> sent.append("down"));
        for (int i = 0; i < 10000; i++) {
            int x = i;
            queue.enqueue(this, 2, () -> sent.append(x));
        }
        queue.enqueue(this, 1, () -> sent.append("hover"));
        queue.enqueue(this, 0, () -> sent.append("up"));
        drain();
        assertEquals("hoverdown9999hoverup", sent.toString());
    }

    @Test public void runningMoveCannotSwallowNextMove() {
        queue.enqueue(this, true, () -> {
            sent.append("a");
            queue.enqueue(this, true, () -> sent.append("b"));
        });
        drain();
        assertEquals("ab", sent.toString());
    }
}
