package com.iiordanov.bVNC.input;

import android.content.Context;
import android.os.Handler;

import com.undatech.opaque.InputCarriable;
import com.undatech.opaque.RdpCommunicator;
import com.undatech.opaque.Viewable;

public class RemoteRdpPointer extends RemotePointer {
    private final static int POINTER_FLAGS_WHEEL = 0x0200; // 512
    private final static int POINTER_FLAGS_WHEEL_NEGATIVE = 0x0100; // 256
    /*
    private final static int MOUSE_BUTTON_NONE = 0x0000;
     */
    private final static int MOUSE_BUTTON_MOVE = 0x0800; // 2048
    private final static int MOUSE_BUTTON_LEFT = 0x1000; // 4096
    private final static int MOUSE_BUTTON_RIGHT = 0x2000; // 8192

    private static final int MOUSE_BUTTON_MIDDLE = 0x4000; // 16384
    private static final int MOUSE_BUTTON_SCROLL_UP = POINTER_FLAGS_WHEEL | 0x0078;
    private static final int MOUSE_BUTTON_SCROLL_DOWN = POINTER_FLAGS_WHEEL | POINTER_FLAGS_WHEEL_NEGATIVE | 0x0088;
    private final RdpCommunicator rdp;
    private int dragModifiers;

    public RemoteRdpPointer(
            RdpCommunicator rdp, Context context, InputCarriable remoteInput,
            Viewable canvas, Handler handler, boolean useDpadAsPointer, boolean debugLogging
    ) {
        super(rdp, context, remoteInput, canvas, handler, useDpadAsPointer, debugLogging);
        this.rdp = rdp;
    }

    private void sendButtonDownOrMoveButtonDown(int x, int y, int metaState) {
        if (prevPointerMask == pointerMask) {
            moveMouseButtonDown(x, y, metaState);
        } else {
            sendPointerEvent(x, y, metaState, false);
        }
    }

    @Override
    public void leftButtonDown(int x, int y, int metaState) {
        pointerMask = MOUSE_BUTTON_LEFT | POINTER_DOWN_MASK;
        sendButtonDownOrMoveButtonDown(x, y, metaState);
    }

    @Override
    public void middleButtonDown(int x, int y, int metaState) {
        pointerMask = MOUSE_BUTTON_MIDDLE | POINTER_DOWN_MASK;
        sendButtonDownOrMoveButtonDown(x, y, metaState);
    }

    @Override
    protected void rightClickMouse(boolean down, int metaState) {
        if (down) rightButtonDown(pointerX, pointerY, metaState);
        else if (prevPointerMask == (MOUSE_BUTTON_RIGHT | POINTER_DOWN_MASK)) releaseHeldButton();
    }

    @Override
    public void rightButtonDown(int x, int y, int metaState) {
        pointerMask = MOUSE_BUTTON_RIGHT | POINTER_DOWN_MASK;
        sendButtonDownOrMoveButtonDown(x, y, metaState);
    }

    @Override
    public void scrollUp(int x, int y, int metaState) {
        rdp.writeWheelEvent(x, y, metaState | remoteInput.getKeyboard().getMetaState(), MOUSE_BUTTON_SCROLL_UP);
    }

    @Override
    public void scrollDown(int x, int y, int metaState) {
        rdp.writeWheelEvent(x, y, metaState | remoteInput.getKeyboard().getMetaState(), MOUSE_BUTTON_SCROLL_DOWN);
    }

    void sendWheelSteps(int steps, int metaState) {
        if (steps == 0) {
            return;
        }
        int flags = steps > 0 ? MOUSE_BUTTON_SCROLL_UP : MOUSE_BUTTON_SCROLL_DOWN;
        int combinedMetaState = metaState | remoteInput.getKeyboard().getMetaState();
        for (int i = 0; i < Math.abs(steps); i++) {
            rdp.writeWheelEvent(pointerX, pointerY, combinedMetaState, flags);
        }
    }

    void sendWheelDelta(int delta, int metaState) {
        int combinedMetaState = metaState | remoteInput.getKeyboard().getMetaState();
        while (delta != 0) {
            // RDP wheel rotation is a signed nine-bit value; no MOVE/button flags.
            int chunk = Math.max(-255, Math.min(255, delta));
            int flags = POINTER_FLAGS_WHEEL | (chunk & 0x01ff);
            rdp.writeWheelEvent(pointerX, pointerY, combinedMetaState, flags);
            delta -= chunk;
        }
    }

    @Override
    public void scrollLeft(int x, int y, int metaState) {
        // TODO: Protocol does not support scrolling left/right yet.
    }

    @Override
    public void scrollRight(int x, int y, int metaState) {
        // TODO: Protocol does not support scrolling left/right yet.
    }

    @Override
    public void moveMouse(int x, int y, int metaState) {
        pointerMask = MOUSE_BUTTON_MOVE;
        sendPointerEvent(x, y, metaState, true);
    }

    @Override
    public void moveMouseButtonDown(int x, int y, int metaState) {
        pointerMask = MOUSE_BUTTON_MOVE;
        sendPointerEvent(x, y, metaState, true);
    }

    @Override
    public void moveMouseButtonUp(int x, int y, int metaState) {
        pointerMask = MOUSE_BUTTON_MOVE;
        sendPointerEvent(x, y, metaState, true);
    }

    public void cancelHeldButtons() {
        if ((prevPointerMask & POINTER_DOWN_MASK) != 0) releaseButton(pointerX, pointerY, 0);
    }

    @Override
    public void releaseButton(int x, int y, int metaState) {
        pointerMask = MOUSE_BUTTON_MOVE;
        sendPointerEvent(x, y, metaState, false);
    }

    /**
     * Sends a pointer event to the server.
     */
    private void sendPointerEvent(int x, int y, int metaState, boolean isMoving) {

        if (canvas == null) return;
        int width = canvas.getImageWidth(), height = canvas.getImageHeight();
        if (width <= 0 || height <= 0) {
            // The framebuffer can disappear during resize. Still finish an active drag.
            if (!isMoving && pointerMask == MOUSE_BUTTON_MOVE) releaseHeldButton();
            return;
        }
        int nextX = Math.max(0, Math.min(x, width - 1));
        int nextY = Math.max(0, Math.min(y, height - 1));
        boolean moved = nextX != pointerX || nextY != pointerY;
        if (moved) {
            canvas.invalidateMousePosition();
            pointerX = nextX;
            pointerY = nextY;
        }
        int modifiers = metaState | remoteInput.getKeyboard().getMetaState();
        boolean dragging = prevPointerMask != 0;
        // Hover events also arrive via releaseButton. Preserve those, but avoid
        // an extra MOVE on every stationary click or drag release.
        if (moved || isMoving || (!dragging && pointerMask == MOUSE_BUTTON_MOVE)) {
            int flags = dragging ? MOUSE_BUTTON_MOVE | POINTER_DOWN_MASK : MOUSE_BUTTON_MOVE;
            if (dragging) dragModifiers |= modifiers;
            rdp.writePointerEvent(pointerX, pointerY, modifiers, flags, false);
        }
        if (!isMoving) {
            releaseHeldButton();
            if (pointerMask != MOUSE_BUTTON_MOVE) {
                prevPointerMask = pointerMask;
                dragModifiers = modifiers;
                rdp.writePointerEvent(pointerX, pointerY, modifiers, pointerMask, false);
            }
        }
        if (moved) canvas.invalidateMousePosition();
    }

    private void releaseHeldButton() {
        if (prevPointerMask == 0) return;
        // The software modifier may have been toggled off before the button UP.
        rdp.writePointerEvent(pointerX, pointerY, dragModifiers, prevPointerMask & ~POINTER_DOWN_MASK, false);
        prevPointerMask = 0;
        dragModifiers = 0;
    }
}
