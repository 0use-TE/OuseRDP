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
    private static volatile WindowsKeyCaptureService connectedService;
    private boolean inputListenerRegistered;

    /** Actual system binding in this process, independent of the settings switch. */
    private static WindowsKeyCaptureService focusedService(RemoteCanvasActivity owner) {
        return session == owner && owner.hasWindowFocus() && owner.canSendCapturedKeys()
                ? connectedService : null;
    }

    public static boolean showAndroidOverview(RemoteCanvasActivity owner) {
        var service = focusedService(owner);
        return service != null && service.performGlobalAction(GLOBAL_ACTION_RECENTS);
    }

    /** Only synthesize a navigation-bar swipe in the calling foreground session. */
    public static boolean switchAndroidTask(RemoteCanvasActivity owner, boolean right) {
        if (android.os.Build.VERSION.SDK_INT < 29 || owner.isInMultiWindowMode()) return false;
        var service = focusedService(owner);
        if (service == null) return false;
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
        return service.dispatchGesture(gesture, null, null);
    }

    public static boolean isConnected() { return connectedService != null; }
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
        if (!inputListenerRegistered) {
            ((InputManager) getSystemService(INPUT_SERVICE)).registerInputDeviceListener(this, null);
            inputListenerRegistered = true;
        }
        connectedService = this;
        android.util.Log.i("OuseKeyboard", "Accessibility service connected");
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        Detector listener = detector.get();
        if (listener != null && KeyboardRules.eligible(event) && listener.inspect(event)) return true;
        return filter(event);
    }

    static boolean fallback(RemoteCanvasActivity activity, KeyEvent event) {
        return connectedService == null && session == activity && filter(event);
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
        chords.release();
        capture.releaseKeys(WindowsKeyCaptureService::sendKey);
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
        if (connectedService == this) {
            connectedService = null;
            try { capture.releaseKeys(WindowsKeyCaptureService::sendKey); }
            catch (RuntimeException error) { android.util.Log.e("OuseKeyboard", "Unable to release remote keys during service shutdown", error); }
            finally {
                chords.release();
                capture.reset();
            }
            if (session != null) session.onKeyboardRoutingChanged(false);
        }
        if (inputListenerRegistered) {
            ((InputManager) getSystemService(INPUT_SERVICE)).unregisterInputDeviceListener(this);
            inputListenerRegistered = false;
        }
        android.util.Log.i("OuseKeyboard", "Accessibility service disconnected");
    }

    @Override
    public void onInputDeviceAdded(int deviceId) {}

    @Override
    public void onInputDeviceChanged(int deviceId) {}

    @Override
    public void onInputDeviceRemoved(int deviceId) {
        chords.remove(deviceId);
        capture.inputDeviceRemoved(deviceId, WindowsKeyCaptureService::sendKey);
        if (session != null) session.releaseRemoteInputs();
    }
}
