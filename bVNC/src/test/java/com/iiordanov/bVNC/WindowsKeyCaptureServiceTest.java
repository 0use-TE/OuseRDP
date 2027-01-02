package com.iiordanov.bVNC;

import android.app.Application;
import android.view.InputDevice;
import android.view.KeyEvent;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 28)
public class WindowsKeyCaptureServiceTest {
    @Test public void twoMissesEnableFallbackUntilAKeyOrProbeConfirmsRecovery() {
        var controller = Robolectric.buildService(WindowsKeyCaptureService.class).create();
        try {
            var service = controller.get();
            service.onServiceConnected();
            var binding = WindowsKeyCaptureService.binding();
            binding.result(false);
            assertTrue(WindowsKeyCaptureService.isConnected());
            binding.result(false);
            assertTrue(WindowsKeyCaptureService.hasBinding());
            assertFalse(WindowsKeyCaptureService.isConnected());
            service.onKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_A));
            assertTrue(WindowsKeyCaptureService.isConnected());
            binding.result(false);
            binding.result(false);
            binding.result(true);
            assertTrue(WindowsKeyCaptureService.isConnected());
            service.onServiceConnected();
            binding.result(false);
            binding.result(false);
            assertTrue(WindowsKeyCaptureService.isConnected());
        } finally { controller.destroy(); }
    }

    @Test public void sessionCanHandleAVisibleShortcutOnlyWhileFilterIsDown() {
        var controller = Robolectric.buildService(WindowsKeyCaptureService.class).create();
        var session = mock(RemoteCanvasActivity.class);
        when(session.hasWindowFocus()).thenReturn(true);
        when(session.canSendCapturedKeys()).thenReturn(true);
        when(session.capturesExtendedShortcuts()).thenReturn(true);
        var keyboard = mock(InputDevice.class);
        when(keyboard.getKeyboardType()).thenReturn(InputDevice.KEYBOARD_TYPE_ALPHABETIC);
        var key = event(keyboard, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_F12,
                KeyEvent.META_CTRL_ON | KeyEvent.META_ALT_ON);
        controller.get().onServiceConnected();
        WindowsKeyCaptureService.attach(session);
        try {
            var binding = WindowsKeyCaptureService.binding();
            assertFalse(WindowsKeyCaptureService.fallback(session, key));
            binding.result(false);
            binding.result(false);
            assertTrue(WindowsKeyCaptureService.fallback(session, key));
            controller.get().onInterrupt();
            assertTrue(WindowsKeyCaptureService.isAndroidKeyboardMode(session));
            binding.result(true);
            assertFalse(WindowsKeyCaptureService.fallback(session, key));
        } finally {
            WindowsKeyCaptureService.detach(session);
            controller.destroy();
        }
    }

    @Test public void deviceFailureDoesNotEscapeOrExposeExceptionMessage() {
        var controller = Robolectric.buildService(WindowsKeyCaptureService.class).create();
        try {
            var service = controller.get();
            service.onServiceConnected();
            KeyEvent broken = spy(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A));
            doThrow(new IllegalStateException("private-input")).when(broken).getDevice();
            assertFalse(service.onKeyEvent(broken));
            String history = WindowsKeyCaptureService.lifecycle(service);
            assertTrue(history.contains("key dispatch IllegalStateException"));
            assertFalse(history.contains("private-input"));
            assertFalse(service.onKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_A)));
            assertTrue(WindowsKeyCaptureService.isConnected());
        } finally { controller.destroy(); }
    }

    @Test public void destroyingOldInstanceDoesNotDisconnectReplacement() {
        var oldController = Robolectric.buildService(WindowsKeyCaptureService.class).create();
        var newController = Robolectric.buildService(WindowsKeyCaptureService.class).create();
        oldController.get().onServiceConnected();
        newController.get().onServiceConnected();
        oldController.destroy();
        assertTrue(WindowsKeyCaptureService.isConnected());
        newController.destroy();
        assertFalse(WindowsKeyCaptureService.isConnected());
    }
    @Test public void bindingStateClearsOnUnbindAndDestroyAndCanReconnect() {
        var controller = Robolectric.buildService(WindowsKeyCaptureService.class).create();
        WindowsKeyCaptureService service = controller.get();
        assertFalse(WindowsKeyCaptureService.isConnected());
        service.onServiceConnected();
        assertTrue(WindowsKeyCaptureService.isConnected());
        service.onServiceConnected();
        service.onUnbind(new android.content.Intent());
        assertFalse(WindowsKeyCaptureService.isConnected());
        service.onServiceConnected();
        assertTrue(WindowsKeyCaptureService.isConnected());
        controller.destroy();
        assertFalse(WindowsKeyCaptureService.isConnected());
    }
    @Test public void physicalShortcutSwitchesRoutingWithoutOpeningRecents() {
        RemoteCanvasActivity session = mock(RemoteCanvasActivity.class);
        when(session.hasWindowFocus()).thenReturn(true);
        when(session.canSendCapturedKeys()).thenReturn(true);
        when(session.capturesExtendedShortcuts()).thenReturn(true);
        InputDevice keyboard = mock(InputDevice.class);
        when(keyboard.isVirtual()).thenReturn(false);
        when(keyboard.getKeyboardType()).thenReturn(InputDevice.KEYBOARD_TYPE_ALPHABETIC);
        WindowsKeyCaptureService service = Robolectric.buildService(WindowsKeyCaptureService.class).create().get();
        WindowsKeyCaptureService.attach(session);
        try {
            int ctrl = KeyEvent.META_CTRL_ON;
            int chord = ctrl | KeyEvent.META_ALT_ON;
            assertTrue(service.onKeyEvent(event(keyboard, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CTRL_LEFT, ctrl)));
            assertTrue(service.onKeyEvent(event(keyboard, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ALT_LEFT, chord)));
            assertTrue(service.onKeyEvent(event(keyboard, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_F12, chord)));
            assertTrue(WindowsKeyCaptureService.isAndroidKeyboardMode(session));
            verify(session).onKeyboardRoutingChanged(true);
            assertTrue(Shadows.shadowOf(service).getGlobalActionsPerformed().isEmpty());
            WindowsKeyCaptureService.detach(session);
            WindowsKeyCaptureService.attach(session);
            assertTrue(WindowsKeyCaptureService.isAndroidKeyboardMode(session));
            RemoteCanvasActivity anotherSession = mock(RemoteCanvasActivity.class);
            WindowsKeyCaptureService.detach(session);
            WindowsKeyCaptureService.attach(anotherSession);
            assertFalse(WindowsKeyCaptureService.isAndroidKeyboardMode(anotherSession));
            WindowsKeyCaptureService.detach(anotherSession);
            when(session.hasWindowFocus()).thenReturn(false);
            assertTrue(service.onKeyEvent(event(keyboard, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_F12, chord)));
            assertTrue(service.onKeyEvent(event(keyboard, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ALT_LEFT, ctrl)));
            assertTrue(service.onKeyEvent(event(keyboard, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_CTRL_LEFT, 0)));
            assertFalse(service.onKeyEvent(event(keyboard, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_F12, chord)));
            assertTrue(Shadows.shadowOf(service).getGlobalActionsPerformed().isEmpty());
        } finally {
            WindowsKeyCaptureService.detach(session);
            service.onInputDeviceRemoved(43);
        }
    }

    private KeyEvent event(InputDevice keyboard, int action, int code, int meta) {
        KeyEvent event = spy(new KeyEvent(0, 0, action, code, 0, meta, 43, 0, 0,
                InputDevice.SOURCE_KEYBOARD));
        doReturn(keyboard).when(event).getDevice();
        return event;
    }
}
