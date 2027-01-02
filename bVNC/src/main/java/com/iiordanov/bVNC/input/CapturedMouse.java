package com.iiordanov.bVNC.input;

import android.view.InputDevice;
import android.view.MotionEvent;

/** Captured mouse coordinates are deltas, independent of Android display bounds. */
public final class CapturedMouse {
    private final ScrollSteps wheel = new ScrollSteps();
    private float remainderX, remainderY;
    private int button;
    private static final int BUTTONS = MotionEvent.BUTTON_PRIMARY | MotionEvent.BUTTON_SECONDARY
            | MotionEvent.BUTTON_TERTIARY;

    public void reset() {
        button = 0;
        wheel.reset();
        remainderX = remainderY = 0;
    }

    public void scrollPad(RemoteRdpPointer pointer, float distance, int meta) {
        pointer.sendWheelDelta(wheel.take(distance), meta);
    }

    static float position(int current, float remainder, float delta, float zoom, int size) {
        if (!(zoom > 0) || Float.isNaN(delta) || Float.isInfinite(delta)) return current;
        return Math.max(0, Math.min(size - 1, current + remainder + delta / zoom));
    }

    public boolean handle(MotionEvent event, RemoteRdpPointer pointer, float zoom,
                          int width, int height, float scrollRate, Runnable controls) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_CANCEL || width <= 0 || height <= 0) {
            pointer.cancelHeldButtons();
            reset();
            return true;
        }
        int meta = event.getMetaState();
        if (action == MotionEvent.ACTION_SCROLL) {
            pointer.sendWheelDelta(wheel.take(event.getAxisValue(MotionEvent.AXIS_VSCROLL) * scrollRate), meta);
            return true;
        }
        int state = event.getButtonState() & BUTTONS;
        if ((state & (MotionEvent.BUTTON_SECONDARY | MotionEvent.BUTTON_TERTIARY))
                == (MotionEvent.BUTTON_SECONDARY | MotionEvent.BUTTON_TERTIARY)) {
            pointer.cancelHeldButtons();
            reset();
            controls.run();
            return true;
        }
        int x = pointer.getX(), y = pointer.getY();
        if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_HOVER_MOVE) {
            boolean pad = event.isFromSource(InputDevice.SOURCE_TOUCHPAD);
            int ax = pad ? MotionEvent.AXIS_RELATIVE_X : MotionEvent.AXIS_X;
            int ay = pad ? MotionEvent.AXIS_RELATIVE_Y : MotionEvent.AXIS_Y;
            // Clamp each sample, so reversing at an edge responds immediately.
            int count = event.getHistorySize();
            for (int i = 0; i <= count; i++) {
                float dx = i == count ? event.getAxisValue(ax) : event.getHistoricalAxisValue(ax, i);
                float dy = i == count ? event.getAxisValue(ay) : event.getHistoricalAxisValue(ay, i);
                float px = position(x, remainderX, dx, zoom, width);
                float py = position(y, remainderY, dy, zoom, height);
                x = Math.round(px);
                y = Math.round(py);
                remainderX = px - x;
                remainderY = py - y;
            }
        }
        // Android can report both DOWN and BUTTON_PRESS for one physical click.
        int next = action == MotionEvent.ACTION_UP ? 0 :
                (state & button) != 0 ? button : Integer.lowestOneBit(state);
        if (next != button) {
            if (button != 0) pointer.releaseButton(x, y, meta);
            button = next;
            switch (next) {
                case MotionEvent.BUTTON_PRIMARY -> pointer.leftButtonDown(x, y, meta);
                case MotionEvent.BUTTON_SECONDARY -> pointer.rightButtonDown(x, y, meta);
                case MotionEvent.BUTTON_TERTIARY -> pointer.middleButtonDown(x, y, meta);
            }
        } else if (x != pointer.getX() || y != pointer.getY()) {
            pointer.moveMouse(x, y, meta);
        }
        return true;
    }
}
