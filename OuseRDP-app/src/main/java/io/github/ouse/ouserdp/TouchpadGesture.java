package io.github.ouse.ouserdp;

import android.view.InputDevice;
import android.view.MotionEvent;

/** One decision per physical contact sequence. Never interpret touch-screen input. */
final class TouchpadGesture {
    enum Action { PASS, HOLD, SCROLL, LEFT, RIGHT, UP, DOWN }
    private int device, peak;
    private float width, height, startX, startY, dx, dy, lastY, scroll;
    private long started;
    private boolean lifting, invalid;

    void reset() {
        peak = 0;
        invalid = lifting = false;
        dx = dy = scroll = 0;
    }

    int fingers() { return peak; }
    float scroll() { return scroll; }

    private static float range(InputDevice pad, int source, int axis, float fallback) {
        InputDevice.MotionRange r = pad == null ? null : pad.getMotionRange(axis, source);
        return r != null && r.getRange() > 0 ? r.getRange() : Math.max(1, fallback);
    }

    Action handle(MotionEvent e, int viewWidth, int viewHeight) {
        int type = e.getActionMasked();
        if (!e.isFromSource(InputDevice.SOURCE_TOUCHPAD)
                && !(e.isFromSource(InputDevice.SOURCE_MOUSE_RELATIVE)
                && e.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER)) return Action.PASS;
        if (type == MotionEvent.ACTION_DOWN || (peak > 0 && e.getDeviceId() != device)) reset();
        if (type == MotionEvent.ACTION_CANCEL) {
            reset();
            return Action.PASS; // CapturedMouse also releases any held button.
        }
        if (type == MotionEvent.ACTION_SCROLL) return peak >= 2 ? Action.HOLD : Action.PASS;
        int count = e.getPointerCount();
        if (peak == 0 && count < 2) return Action.PASS;
        if (peak == 0) {
            device = e.getDeviceId();
            InputDevice pad = e.getDevice();
            width = range(pad, e.getSource(), MotionEvent.AXIS_X, viewWidth);
            height = range(pad, e.getSource(), MotionEvent.AXIS_Y, viewHeight);
        }
        if (count > 4 || e.getButtonState() != 0 || (lifting && type == MotionEvent.ACTION_POINTER_DOWN))
            invalid = true;
        if (!invalid && !lifting && count >= peak) {
            float x = 0, y = 0;
            for (int i = 0; i < count; i++) {
                x += e.getX(i);
                y += e.getY(i);
            }
            x /= width * count;
            y /= height * count;
            if (count > peak) {
                peak = count;
                started = e.getEventTime();
                startX = x;
                startY = lastY = y;
                dx = dy = 0;
            }
            dx = x - startX;
            dy = y - startY;
            // Delay scrolling briefly while the third/fourth finger is landing.
            if (peak == 2 && type == MotionEvent.ACTION_MOVE && e.getEventTime() - started >= 60
                    && Math.abs(dy) > .008f && Math.abs(dy) > Math.abs(dx)) {
                scroll = (y - lastY) * 24f;
                lastY = y;
                return Action.SCROLL;
            }
        }
        if (type == MotionEvent.ACTION_POINTER_UP) lifting = true;
        if (type != MotionEvent.ACTION_UP) return Action.HOLD;
        if (invalid || peak < 3 || e.getEventTime() - started > 1200) return Action.HOLD;
        if (Math.abs(dx) >= .09f && Math.abs(dx) > 1.5f * Math.abs(dy))
            return dx < 0 ? Action.LEFT : Action.RIGHT;
        if (Math.abs(dy) >= .12f && Math.abs(dy) > 1.5f * Math.abs(dx))
            return dy < 0 ? Action.UP : Action.DOWN;
        return Action.HOLD;
    }
}
