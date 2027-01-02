package com.iiordanov.bVNC.input;

import android.view.MotionEvent;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import static android.view.MotionEvent.*;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

@RunWith(RobolectricTestRunner.class)
public class CapturedMouseTest {
    private final CapturedMouse mouse = new CapturedMouse();
    private final RemoteRdpPointer pointer = mock(RemoteRdpPointer.class);
    private final Runnable menu = mock(Runnable.class);

    private void send(int action, float x, float y, int buttons) {
        PointerProperties props = new PointerProperties();
        props.id = 0;
        props.toolType = TOOL_TYPE_MOUSE;
        PointerCoords coords = new PointerCoords();
        coords.x = x;
        coords.y = y;
        MotionEvent e = MotionEvent.obtain(0, 1, action, 1, new PointerProperties[]{props},
                new PointerCoords[]{coords}, 0, buttons, 1, 1, 1, 0,
                android.view.InputDevice.SOURCE_MOUSE_RELATIVE, 0);
        try { assertTrue(mouse.handle(e, pointer, 2, 1920, 1080, 1, menu)); }
        finally { e.recycle(); }
    }

    @Test public void reachesBothEdgesAndReversesImmediately() {
        when(pointer.getY()).thenReturn(100);
        send(ACTION_MOVE, 0, -5000, 0);
        verify(pointer).moveMouse(0, 0, 0);
        when(pointer.getY()).thenReturn(0);
        send(ACTION_MOVE, 0, 2, 0);
        verify(pointer).moveMouse(0, 1, 0);
        send(ACTION_MOVE, 8000, 6000, 0);
        verify(pointer).moveMouse(1919, 1079, 0);
    }

    @Test public void keepsSubpixelMovementAndIgnoresButtonCoordinates() {
        send(ACTION_MOVE, .5f, .5f, 0);
        send(ACTION_MOVE, .5f, .5f, 0);
        verify(pointer).moveMouse(1, 1, 0);
        send(ACTION_DOWN, 99, 99, BUTTON_PRIMARY);
        send(ACTION_BUTTON_PRESS, 99, 99, BUTTON_PRIMARY);
        send(ACTION_MOVE, 4, 0, BUTTON_PRIMARY);
        send(ACTION_BUTTON_RELEASE, 0, 0, 0);
        send(ACTION_UP, 0, 0, 0);
        verify(pointer).leftButtonDown(0, 0, 0);
        verify(pointer).releaseButton(0, 0, 0);
    }

    @Test public void menuGestureReleasesDrag() {
        send(ACTION_DOWN, 0, 0, BUTTON_SECONDARY);
        send(ACTION_BUTTON_PRESS, 0, 0, BUTTON_SECONDARY | BUTTON_TERTIARY);
        verify(pointer).cancelHeldButtons();
        verify(menu).run();
    }
}
