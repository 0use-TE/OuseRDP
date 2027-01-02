# Keyboard service recovery

The settings switch, a system-bound service, and the local `onServiceConnected`
callback are distinct states. While visible, the app checks the connection and
key filtering flag on a worker thread. Two failed probes allow the session
window to handle keys Android still delivers to it. System shortcuts may remain
unavailable. A successful probe or real key callback restores service routing.
Checks from an older connection cannot invalidate its replacement.
Settings allows four seconds for binding at startup and after a healthy poll.
When unavailable, the session controls include recovery instructions.
`onUnbind` and `onDestroy` clear connection state and listener registration for their own instance only,
so an old instance cannot disconnect its replacement.

The launcher and session monitor while visible. Without privileged permission,
the recovery action opens the public accessibility settings entry. An optional
highlight hint identifies OuseRDP; OEM settings may ignore it. Android 16/ZUI
protects the service-details action with a permission unavailable to ordinary
apps, so it is not used. SecurityException and missing-activity failures fall
back to general settings, then a short instruction if settings cannot open.
The user can toggle only OuseRDP off and on there.

Optional ADB setup after installing this version:

```sh
adb shell pm grant io.github.ouse.ouserdp android.permission.WRITE_SECURE_SETTINGS
```

With this explicit grant, an enabled but unavailable service can rebind on app
resume if there is no live binding and another service remains enabled.
Recovery removes only OuseRDP from the enabled-service list and restores
it after 700 ms. It rereads the list to preserve concurrent changes to other
services. A persisted pending marker completes interrupted recovery. It respects
a globally disabled accessibility setting and never starts a new recovery for a
service the user disabled. Automatic attempts have a one-minute cooldown; no
boot receiver or perpetual polling service is added.

The settings diagnostics export includes up to twelve keyboard lifecycle and
failure records, this app's service state and up to eight
historical process exits, together with bounded RDP session metadata, through
Android's document picker. It does not record keystrokes,
remote credentials, or other apps' events. Native crashes and OEM process kills
remain separate causes requiring their own diagnosis; this change does not
claim to prevent them.
