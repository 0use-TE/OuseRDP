package com.iiordanov.bVNC;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.hardware.input.InputManager;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;

public final class WindowsKeyCaptureService extends AccessibilityService
        implements InputManager.InputDeviceListener {
    // The service callbacks and activity lifecycle both run on the main thread.
    private static final WindowsKeyCapture capture = new WindowsKeyCapture();
    private static final ChordCapture chords = new ChordCapture();
    private static final ChordCapture.Sink sink = new ChordCapture.Sink() {
        public void original(KeyEvent key) { captureKey(key, true, true, KeyboardRules.prefs(session)); }
        public void chord(int[] keys) {
            if (session != null && session.canSendCapturedKeys() &&
                    session.getRemoteConnection().getRfbConn() instanceof com.undatech.opaque.RdpCommunicator backend)
                backend.sendShortcut(keys);
        }
    };
    private static RemoteCanvasActivity session;
    private static volatile KeyboardBinding connection;
    static KeyboardBinding binding() { return connection; }
    public static boolean hasBinding() { return connection != null; }

    public static void checkBinding() {
        KeyboardBinding current = connection;
        if (current != null) current.check();
    }

    private static final String DIAGNOSTICS = "ouseKeyboardLifecycle";
    private static final int LIMIT = 12;
    private long lastFailure;
    private int suppressed;

    // Only fixed lifecycle labels and exception types. No key data or exception messages.
    void note(String phase) {
        try {
            recordEvent(phase);
        } catch (RuntimeException unavailable) {
            android.util.Log.w("OuseKeyboard", "Lifecycle storage unavailable");
        }
    }

    private void recordEvent(String phase) {
        var prefs = getSharedPreferences(DIAGNOSTICS, MODE_PRIVATE);
        int i = prefs.getInt("next", 0);
        prefs.edit().putString("event" + i, System.currentTimeMillis() + " " + phase)
                .putInt("next", (i + 1) % LIMIT).apply();
    }

    void failure(String phase, RuntimeException error) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (lastFailure != 0 && now - lastFailure < 10000) { suppressed++; return; }
        String issue = phase + " " + error.getClass().getSimpleName();
        if (error.getStackTrace().length > 0) issue += " at " + error.getStackTrace()[0];
        if (suppressed > 0) issue += " suppressed=" + suppressed;
        lastFailure = now;
        suppressed = 0;
        android.util.Log.w("OuseKeyboard", issue);
        note(issue);
    }

    public static String lifecycle(Context context) {
        var prefs = context.getSharedPreferences(DIAGNOSTICS, MODE_PRIVATE);
        int next = prefs.getInt("next", 0);
        var summary = new StringBuilder();
        for (int i = 0; i < LIMIT; i++) {
            String entry = prefs.getString("event" + ((next + i) % LIMIT), null);
            if (entry != null) summary.append("Keyboard: ").append(entry).append('\n');
        }
        return summary.toString();
    }
    private boolean inputListenerRegistered;

    private static WindowsKeyCaptureService focusedService(RemoteCanvasActivity owner) {
        KeyboardBinding current = connection;
        return current != null && session == owner && owner.hasWindowFocus() && owner.canSendCapturedKeys()
                ? current.service : null;
    }

    public static boolean showAndroidOverview(RemoteCanvasActivity owner) {
        var service = focusedService(owner);
        if (service == null) return false;
        try { return service.performGlobalAction(GLOBAL_ACTION_RECENTS); }
        catch (RuntimeException unavailable) { service.failure("overview", unavailable); return false; }
    }

    /** Only synthesize a navigation-bar swipe in the calling foreground session. */
    public static boolean switchAndroidTask(RemoteCanvasActivity owner, boolean right) {
        if (android.os.Build.VERSION.SDK_INT < 29 || owner.isInMultiWindowMode()) return false;
        var service = focusedService(owner);
        if (service == null) return false;
        try { return service.swipe(owner, right); }
        catch (RuntimeException unavailable) { service.failure("task swipe", unavailable); return false; }
    }

    @android.annotation.TargetApi(29)
    private boolean swipe(RemoteCanvasActivity owner, boolean right) {
        var decor = owner.getWindow().getDecorView();
        var insets = decor.getRootWindowInsets();
        if (decor.getDisplay() == null || decor.getDisplay().getDisplayId() != 0 || insets == null) return false;
        var gestures = insets.getSystemGestureInsets();
        // A three-button navigation bar must never receive a simulated swipe.
        if (gestures.left <= 0 || gestures.right <= 0 || gestures.bottom <= 0) return false;
        android.graphics.Point size = new android.graphics.Point();
        decor.getDisplay().getRealSize(size);
        if (size.x < 200 || size.y < 200) return false;
        var path = new android.graphics.Path();
        path.moveTo(size.x * (right ? .26f : .74f), size.y - 2);
        path.lineTo(size.x * (right ? .74f : .26f), size.y - 2);
        var gesture = new android.accessibilityservice.GestureDescription.Builder()
                .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 180))
                .build();
        return dispatchGesture(gesture, null, null);
    }

    public static boolean isConnected() {
        KeyboardBinding current = connection;
        return current != null && current.usable();
    }
    private static java.lang.ref.WeakReference<RemoteCanvasActivity> modeOwner = new java.lang.ref.WeakReference<>(null);

    public static boolean isEnabled(Context context) {
        AccessibilityManager manager = (AccessibilityManager)
                context.getSystemService(Context.ACCESSIBILITY_SERVICE);
        ComponentName component = new ComponentName(context, WindowsKeyCaptureService.class);
        for (AccessibilityServiceInfo service : manager.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
            if (component.equals(ComponentName.unflattenFromString(service.getId()))) {
                return true;
            }
        }
        return false;
    }

    static void attach(RemoteCanvasActivity activity) {
        if (session != activity) {
            capture.releaseKeys(WindowsKeyCaptureService::sendKey);
            chords.release();
            session = activity;
            if (modeOwner.get() != activity) {
                capture.useRemoteKeyboard();
                modeOwner = new java.lang.ref.WeakReference<>(activity);
            }
        }
    }

    static void detach(RemoteCanvasActivity activity) {
        if (session == activity) {
            releaseKeys(activity);
            session = null;
        }
    }

    static void releaseKeys(RemoteCanvasActivity activity) {
        if (session == activity) {
            chords.release();
            capture.releaseKeys(activity::sendCapturedKey);
        }
    }

    private static void sendKey(KeyEvent event) {
        if (session != null) {
            session.sendCapturedKey(event);
        }
    }

    public static boolean isAndroidKeyboardMode(RemoteCanvasActivity activity) {
        return session == activity && capture.isAndroidKeyboardMode();
    }

    public interface Detector { boolean inspect(KeyEvent event); }
    private static java.lang.ref.WeakReference<Detector> detector = new java.lang.ref.WeakReference<>(null);

    public static void listen(Detector target) { detector = new java.lang.ref.WeakReference<>(target); }
    public static void stopListening(Detector target) { if (detector.get() == target) detector.clear(); }

    public static void route(RemoteCanvasActivity activity, boolean local) {
        if (session != activity) return;
        activity.releaseRemoteInputs();
        capture.setAndroidKeyboardMode(local);
        activity.onKeyboardRoutingChanged(local);
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        connection = new KeyboardBinding(this);
        note("connected");
        if (!inputListenerRegistered) try {
            ((InputManager) getSystemService(INPUT_SERVICE)).registerInputDeviceListener(this, null);
            inputListenerRegistered = true;
        } catch (RuntimeException denied) { failure("input listener", denied); }
        android.util.Log.i("OuseKeyboard", "Accessibility service connected");
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        KeyboardBinding current = connection;
        if (current != null) {
            if (current.service != this) return false;
            current.delivered();
        }
        try {
            Detector listener = detector.get();
            if (listener != null && KeyboardRules.eligible(event) && listener.inspect(event)) return true;
            return filter(event);
        } catch (RuntimeException error) {
            failure("key dispatch", error);
            resetInput();
            return false;
        }
    }

    // Discard partial chords without changing the user's Android/Windows choice.
    public static void resetShortcuts() {
        resetInput();
        checkBinding();
    }

    static void resetInput() {
        boolean local = capture.isAndroidKeyboardMode();
        capture.reset();
        capture.setAndroidKeyboardMode(local);
        chords.reset();
        if (session != null) {
            try { session.releaseRemoteInputs(); }
            catch (RuntimeException ignored) { android.util.Log.w("OuseKeyboard", "Session no longer available"); }
        }
    }

    static boolean fallback(RemoteCanvasActivity activity, KeyEvent event) {
        if (isConnected() || session != activity) return false;
        try { return filter(event); }
        catch (RuntimeException error) {
            if (connection != null) connection.service.failure("activity fallback", error);
            resetInput();
            return false;
        }
    }

    private static boolean filter(KeyEvent event) {
        boolean sessionActive = session != null && session.hasWindowFocus()
                && session.canSendCapturedKeys();
        if (!sessionActive) {
            chords.release();
            capture.releaseKeys(WindowsKeyCaptureService::sendKey);
        }
        boolean extended = session != null && session.capturesExtendedShortcuts();
        InputDevice device = event.getDevice();
        boolean physicalKeyboard = extended ? KeyboardRules.eligible(event)
                : event.isFromSource(InputDevice.SOURCE_KEYBOARD) && device != null && !device.isVirtual()
                && device.getKeyboardType() == InputDevice.KEYBOARD_TYPE_ALPHABETIC;
        android.content.SharedPreferences rules = extended && sessionActive && physicalKeyboard
                ? KeyboardRules.prefs(session) : null;
        if (chords.filter(event, capture.isAndroidKeyboardMode() ? null : rules, sink)) return true;
        return captureKey(event, sessionActive && physicalKeyboard, extended, rules);
    }

    private static boolean captureKey(KeyEvent event, boolean active, boolean extended,
                                      android.content.SharedPreferences rules) {
        boolean previousMode = capture.isAndroidKeyboardMode();
        boolean handled = capture.onKeyEvent(event, active,
                extended, WindowsKeyCaptureService::sendKey,
                rules == null ? 0 : KeyboardRules.target(rules, event),
                rules == null ? KeyEvent.KEYCODE_F12 : rules.getInt(KeyboardRules.SWITCH, KeyEvent.KEYCODE_F12));
        if (session != null && previousMode != capture.isAndroidKeyboardMode()) {
            session.releaseRemoteInputs();
            session.onKeyboardRoutingChanged(capture.isAndroidKeyboardMode());
        }
        return handled;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // This service only requests key filtering.
    }

    @Override
    public void onInterrupt() {
        if (connection == null || connection.service != this) return;
        resetInput();
        note("interrupted");
    }

    @Override
    public boolean onUnbind(Intent intent) {
        cleanup();
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        cleanup();
        super.onDestroy();
    }

    private void cleanup() {
        // An older instance may finish destroying after its replacement connected.
        // It must not clear the new connection or its keyboard state.
        if (connection != null && connection.service == this) {
            connection = null;
            resetInput();
            note("disconnected");
        }
        if (inputListenerRegistered) {
            inputListenerRegistered = false;
            try { ((InputManager) getSystemService(INPUT_SERVICE)).unregisterInputDeviceListener(this); }
            catch (RuntimeException unavailable) { failure("listener removal", unavailable); }
        }
    }

    @Override
    public void onInputDeviceAdded(int deviceId) {}

    @Override
    public void onInputDeviceChanged(int deviceId) {}

    @Override
    public void onInputDeviceRemoved(int deviceId) {
        if (connection != null && connection.service != this) return;
        try {
            chords.remove(deviceId);
            capture.inputDeviceRemoved(deviceId, WindowsKeyCaptureService::sendKey);
            if (session != null) session.releaseRemoteInputs();
        } catch (RuntimeException unavailable) {
            failure("device removal", unavailable);
            resetInput();
        }
    }
}
