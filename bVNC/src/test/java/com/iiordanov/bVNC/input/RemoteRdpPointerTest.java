package com.iiordanov.bVNC.input;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import android.os.Handler;
import android.os.Looper;

import com.undatech.opaque.InputCarriable;
import com.undatech.opaque.RdpCommunicator;
import com.undatech.opaque.Viewable;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

@RunWith(RobolectricTestRunner.class)
public class RemoteRdpPointerTest {
    private RemoteRdpPointer createPointer(Viewable canvas, RdpCommunicator rdp) {
        InputCarriable input = mock(InputCarriable.class);
        when(input.getKeyboard()).thenReturn(mock(com.undatech.opaque.input.RemoteKeyboard.class));
        return new RemoteRdpPointer(rdp, RuntimeEnvironment.getApplication(), input, canvas,
                new Handler(Looper.getMainLooper()), false, false);
    }

    @Test public void stationaryClickOnlySendsDownAndUpAndReleasesOriginalModifiers() {
        Viewable canvas = mock(Viewable.class);
        when(canvas.getImageWidth()).thenReturn(800);
        when(canvas.getImageHeight()).thenReturn(600);
        RdpCommunicator rdp = mock(RdpCommunicator.class);
        RemoteRdpPointer pointer = createPointer(canvas, rdp);
        pointer.leftButtonDown(0, 0, 4);
        pointer.releaseButton(0, 0, 0);
        pointer.cancelHeldButtons();
        verify(rdp).writePointerEvent(0, 0, 4, 0x9000, false);
        verify(rdp).writePointerEvent(0, 0, 4, 0x1000, false);
        verifyNoMoreInteractions(rdp);
        verify(canvas, times(0)).invalidateMousePosition();
    }

    @Test public void missingFramebufferDropsMovesButStillEndsDragAtLastValidPoint() {
        Viewable canvas = mock(Viewable.class);
        RdpCommunicator rdp = mock(RdpCommunicator.class);
        RemoteRdpPointer pointer = createPointer(canvas, rdp);
        pointer.moveMouse(50, 60, 0);
        pointer.leftButtonDown(50, 60, 0);
        verifyNoInteractions(rdp);
        when(canvas.getImageWidth()).thenReturn(80);
        when(canvas.getImageHeight()).thenReturn(60);
        pointer.leftButtonDown(90, 60, 0);
        when(canvas.getImageHeight()).thenReturn(0);
        pointer.releaseButton(0, 0, 0);
        pointer.cancelHeldButtons();
        verify(rdp).writePointerEvent(79, 59, 0, 0x0800, false);
        verify(rdp).writePointerEvent(79, 59, 0, 0x9000, false);
        verify(rdp).writePointerEvent(79, 59, 0, 0x1000, false);
        verifyNoMoreInteractions(rdp);
    }

    @Test public void hardwareRightClickReleasesExactlyOnce() {
        Viewable canvas = mock(Viewable.class);
        when(canvas.getImageWidth()).thenReturn(800);
        when(canvas.getImageHeight()).thenReturn(600);
        RdpCommunicator rdp = mock(RdpCommunicator.class);
        RemoteRdpPointer pointer = createPointer(canvas, rdp);
        pointer.rightClickMouse(true, 0);
        pointer.rightClickMouse(false, 0);
        pointer.cancelHeldButtons();
        org.mockito.InOrder order = org.mockito.Mockito.inOrder(rdp);
        order.verify(rdp).writePointerEvent(0, 0, 0, 0xa000, false);
        order.verify(rdp).writePointerEvent(0, 0, 0, 0x2000, false);
        verifyNoMoreInteractions(rdp);
    }

    @Test
    public void moveDragReleaseAndLegacyWheelAreOrderedWithoutDuplicatePresses() {
        Viewable canvas = mock(Viewable.class);
        when(canvas.getImageWidth()).thenReturn(800);
        when(canvas.getImageHeight()).thenReturn(600);
        RdpCommunicator rdp = mock(RdpCommunicator.class);
        RemoteRdpPointer pointer = createPointer(canvas, rdp);
        pointer.moveMouse(20, 30, 0);
        pointer.leftButtonDown(20, 30, 0);
        pointer.leftButtonDown(21, 31, 0);
        pointer.releaseButton(22, 32, 0);
        pointer.scrollUp(22, 32, 0);
        pointer.scrollDown(22, 32, 0);
        pointer.cancelHeldButtons();

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(rdp);
        order.verify(rdp).writePointerEvent(20, 30, 0, 0x0800, false);
        order.verify(rdp).writePointerEvent(20, 30, 0, 0x9000, false);
        order.verify(rdp).writePointerEvent(21, 31, 0, 0x8800, false);
        order.verify(rdp).writePointerEvent(22, 32, 0, 0x8800, false);
        order.verify(rdp).writePointerEvent(22, 32, 0, 0x1000, false);
        order.verify(rdp).writeWheelEvent(22, 32, 0, 0x0278);
        order.verify(rdp).writeWheelEvent(22, 32, 0, 0x0388);
        verifyNoMoreInteractions(rdp);
    }

    @Test
    public void wheelNotchesLeaveThePointerAndMouseButtonsAlone() {
        Viewable canvas = mock(Viewable.class);
        RdpCommunicator rdp = mock(RdpCommunicator.class);
        InputCarriable input = mock(InputCarriable.class);
        com.undatech.opaque.input.RemoteKeyboard keyboard =
                mock(com.undatech.opaque.input.RemoteKeyboard.class);
        when(input.getKeyboard()).thenReturn(keyboard);
        when(keyboard.getMetaState()).thenReturn(4);

        RemoteRdpPointer pointer = new RemoteRdpPointer(rdp, RuntimeEnvironment.getApplication(),
                input, canvas, new Handler(Looper.getMainLooper()), false, false);
        pointer.setX(400);
        pointer.setY(300);
        pointer.sendWheelSteps(0, 0);
        pointer.sendWheelSteps(2, 1);
        pointer.sendWheelSteps(-1, 0);
        pointer.sendWheelDelta(30, 1);
        pointer.sendWheelDelta(-30, 0);
        pointer.sendWheelDelta(0, 0);
        pointer.sendWheelDelta(300, 0);

        verify(rdp, times(2)).writeWheelEvent(400, 300, 5, 0x0278);
        verify(rdp).writeWheelEvent(400, 300, 4, 0x0388);
        verify(rdp).writeWheelEvent(400, 300, 5, 0x021e);
        verify(rdp).writeWheelEvent(400, 300, 4, 0x03e2);
        verify(rdp).writeWheelEvent(400, 300, 4, 0x02ff);
        verify(rdp).writeWheelEvent(400, 300, 4, 0x022d);
        verifyNoMoreInteractions(rdp);
        verifyNoInteractions(canvas);
        assertEquals(400, pointer.getX());
        assertEquals(300, pointer.getY());
    }
}
