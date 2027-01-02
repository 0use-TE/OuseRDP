package com.iiordanov.bVNC;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;

/** One object per connection, including when Android reuses a Service instance. */
final class KeyboardBinding {
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean probing = new AtomicBoolean();
    private static final int FILTER = AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
    private final Handler main = new Handler(Looper.getMainLooper());
    final WindowsKeyCaptureService service;
    private int misses;
    private long nextProbe;
    private boolean requested;
    private long events;

    KeyboardBinding(WindowsKeyCaptureService service) { this.service = service; }

    boolean usable() { return misses < 2; }

    void delivered() {
        events++;
        if (misses != 0) result(true);
    }

    void result(boolean ok) {
        boolean before = usable();
        if (ok) {
            misses = 0;
            requested = false;
        } else if (misses < 2) misses++;
        if (before != usable() && WindowsKeyCaptureService.binding() == this) {
            if (!ok) WindowsKeyCaptureService.resetInput();
            service.note(ok ? "filter restored" : "filter unavailable");
        }
    }

    // Called only by a visible activity. Never perform a health RPC on a key event.
    void check() {
        long now = SystemClock.elapsedRealtime();
        if (now < nextProbe || !probing.compareAndSet(false, true)) return;
        nextProbe = now + (misses == 0 ? 5000 : 1500);
        long serial = events;
        worker.execute(() -> {
            AccessibilityServiceInfo info = null;
            try { info = service.getServiceInfo(); }
            catch (RuntimeException unavailable) { /* require confirmation before fallback */ }
            AccessibilityServiceInfo observed = info;
            main.post(() -> {
                probing.set(false);
                if (WindowsKeyCaptureService.binding() != this || events != serial) return;
                boolean ok = observed != null && (observed.flags & FILTER) != 0;
                result(ok);
                if (ok || observed == null || requested) return;
                // Reassert only our declared runtime flag, never toggle system access here.
                requested = true;
                try {
                    observed.flags |= FILTER;
                    service.setServiceInfo(observed);
                    service.note("requested key filter");
                } catch (RuntimeException denied) { service.failure("filter request", denied); }
            });
        });
    }
}
