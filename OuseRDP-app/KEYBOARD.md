# Keyboard routing

In 0.1.19 the session panel selects Windows, Android, or custom routing. A long
press on the floating control switches local and remote routing. The default
switch can be changed to Ctrl+Alt with any of F1–F12. The one-shot detector in
Settings reports the device, key code and scan code only while armed and focused.
Explicit mappings are keyed by vendor, product, name and scan code (or key code
when no scan code exists). Identical keyboards can therefore share mappings.
Ordinary app dispatch is a fallback for events Android delivers without the
accessibility service. Firmware and system-reserved keys may never arrive.

By default Ctrl+Alt+F12 toggles keyboard routing between Windows (the default) and Android
while a connected OuseRDP session has focus and keyboard accessibility is enabled.
Android mode passes keyboard events to the system and prevents remaining events
from being forwarded by the remote canvas. It does not emulate app switching.
A large banner identifies Android mode and shows the shortcut to return.

Ctrl+Alt+Tab and Alt+Win+Tab have no special local mapping. In Windows mode they
follow the existing Windows shortcut forwarding. Holding Ctrl or Alt alone does
not switch modes. Long-press repeats of F12 do not toggle again.

Switching releases captured remote keys and consumes the rest of the physical
chord in both directions. The mode survives app switching for the same session;
a new session or restarting the accessibility service defaults to Windows.
