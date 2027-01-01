package com.iiordanov.bVNC.input;

import static org.mockito.Mockito.*;

import android.content.ContextWrapper;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

import com.undatech.opaque.InputCarriable;
import com.undatech.opaque.Viewable;

import java.util.concurrent.TimeUnit;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;

@RunWith(RobolectricTestRunner.class)
public class RdpTapTest {
    private RemoteRdpPointer pointer;
    private TouchInputHandlerDirectSwipePan handler;

    @Before public void setUp() {
        Viewable canvas = mock(Viewable.class);
        when(canvas.getContext()).thenReturn(new ContextWrapper(RuntimeEnvironment.getApplication()) {
            @Override public String getPackageName() { return "io.github.ouse.ouserdp"; }
        });
        when(canvas.getZoomFactor()).thenReturn(1f);
        when(canvas.getHandler()).thenReturn(new Handler(Looper.getMainLooper()));
        pointer = mock(RemoteRdpPointer.class);
        InputCarriable input = mock(InputCarriable.class);
        when(input.getPointer()).thenReturn(pointer);
        handler = new TouchInputHandlerDirectSwipePan(mock(TouchInputDelegate.class), canvas, input, false, 1f);
    }

    private void tap(int x) {
        long start = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(start, start, MotionEvent.ACTION_DOWN, x, 90, 0);
        MotionEvent up = MotionEvent.obtain(start, start + 40, MotionEvent.ACTION_UP, x, 90, 0);
        handler.gestureDetector.onTouchEvent(down);
        handler.gestureDetector.onTouchEvent(up);
        down.recycle();
        up.recycle();
    }

    @Test public void singleTapClicksBeforeTimeoutAndDoesNotRepeat() {
        tap(80);
        verify(pointer).leftButtonDown(80, 90, 0);
        verify(pointer).releaseButton(80, 90, 0);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(ViewConfiguration.getDoubleTapTimeout() + 1,
                TimeUnit.MILLISECONDS);
        verifyNoMoreInteractions(pointer);
    }

    @Test public void nearbySecondTapAddsOnlyOneClickAtFirstLocation() {
        tap(80);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(120, TimeUnit.MILLISECONDS);
        tap(82);
        verify(pointer, times(2)).leftButtonDown(80, 90, 0);
        verify(pointer, times(2)).releaseButton(80, 90, 0);
        verifyNoMoreInteractions(pointer);
    }

    @Test public void cancelledDragReleasesButtonsWithoutClicking() {
        MotionEvent cancel = MotionEvent.obtain(0, 10, MotionEvent.ACTION_CANCEL, 80, 90, 0);
        handler.onTouchEvent(cancel);
        cancel.recycle();
        verify(pointer).cancelHeldButtons();
        verifyNoMoreInteractions(pointer);
    }
}
