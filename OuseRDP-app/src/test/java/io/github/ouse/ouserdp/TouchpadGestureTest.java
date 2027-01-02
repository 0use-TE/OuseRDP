package io.github.ouse.ouserdp;

import android.view.InputDevice;
import android.view.MotionEvent;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static android.view.MotionEvent.*;
import static io.github.ouse.ouserdp.TouchpadGesture.Action.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36, application = android.app.Application.class)
public class TouchpadGestureTest {
    private final TouchpadGesture pad = new TouchpadGesture();
    private int source = InputDevice.SOURCE_TOUCHPAD;

    private TouchpadGesture.Action send(int type, int count, int x, int y, int time) {
        PointerProperties[] props = new PointerProperties[count];
        PointerCoords[] coords = new PointerCoords[count];
        for (int i = 0; i < count; i++) {
            props[i] = new PointerProperties();
            props[i].id = i;
            props[i].toolType = TOOL_TYPE_FINGER;
            coords[i] = new PointerCoords();
            coords[i].x = x + 10*i;
            coords[i].y = y + 10*i;
        }
        if (type == ACTION_POINTER_UP || type == ACTION_POINTER_DOWN)
            type |= (count-1) << ACTION_POINTER_INDEX_SHIFT;
        MotionEvent event = MotionEvent.obtain(0, time, type, count, props, coords, 0, 0,
                1, 1, 921, 0, source, 0);
        try { return pad.handle(event, 1000, 800); } finally { event.recycle(); }
    }

    private TouchpadGesture.Action swipe(int count, int dx, int dy) {
        send(ACTION_DOWN, 1, 400, 300, 0);
        for (int i = 2; i <= count; i++) send(ACTION_POINTER_DOWN, i, 400, 300, i * 10);
        send(ACTION_MOVE, count, 400 + dx, 300 + dy, 140);
        for (int i = count; i > 1; i--) send(ACTION_POINTER_UP, i, 400 + dx, 300 + dy, 190-i);
        return send(ACTION_UP, 1, 100, 100, 210);
    }

    @Test public void directionsAndPeakCountSurviveFingerLifts() {
        assertEquals(LEFT, swipe(3,-180,0));
        assertEquals(3, pad.fingers());
        assertEquals(RIGHT, swipe(4,180,0));
        assertEquals(4, pad.fingers());
        assertEquals(UP, swipe(3,0,-150));
        assertEquals(DOWN, swipe(3,0,150));
    }

    @Test public void ambiguousSwipesAndExtraContactsDoNothing() {
        assertEquals(HOLD, swipe(3,30,10));
        assertEquals(HOLD, swipe(3,150,120));
        assertEquals(HOLD, swipe(5,180,0));
    }

    @Test public void scrollWaitsForFingerLandingAndCancelResets() {
        assertEquals(PASS, send(ACTION_DOWN,1,0,0,0));
        assertEquals(HOLD, send(ACTION_POINTER_DOWN,2,0,0,5));
        assertEquals(HOLD, send(ACTION_MOVE,2,0,20,30));
        assertEquals(SCROLL, send(ACTION_MOVE,2,0,50,100));
        assertTrue(pad.scroll() > 0);
        assertEquals(HOLD, send(ACTION_POINTER_DOWN,3,0,50,120));
        assertEquals(PASS, send(ACTION_CANCEL,3,0,50,200));
        assertEquals(0, pad.fingers());
    }

    @Test public void ordinaryMouseAndTouchscreenBypassRecognizer() {
        source = InputDevice.SOURCE_TOUCHSCREEN;
        assertEquals(PASS, swipe(3,180,0));
        source = InputDevice.SOURCE_MOUSE;
        assertEquals(PASS, swipe(4,180,0));
    }
}
