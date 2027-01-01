package io.github.ouse.ouserdp;

import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import com.iiordanov.bVNC.KeyboardRules;
import io.github.ouse.deskkeys.IKeyRoute;

/** One binding per resumed window. Only focus, mode and lifecycle transitions publish. */
final class DeskKeysLink implements ServiceConnection {
    static final String ENABLED = "deskKeysCooperation";
    static final String PACKAGE = "io.github.ouse.deskkeys";
    static final int RELEASE = -1, LOCAL = 0, REMOTE = 1, DETECT = 2;
    private final Activity activity;
    private final Binder token = new Binder();
    private IKeyRoute service;
    private boolean resumed, bound, acknowledged;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int retries;
    private int[] lastLocal = new int[0];
    private final Runnable retry = this::rebind;
    private void rebind() {
        if (!resumed) return;
        if (bound) activity.unbindService(this);
        bound = false;
        resume();
    }

    private void retryLater() {
        handler.removeCallbacks(retry);
        if (resumed && retries < 5) handler.postDelayed(retry, 250L << retries++);
    }
    private int desired = RELEASE, sent = RELEASE, display = -1;

    DeskKeysLink(Activity activity) { this.activity = activity; }

    static int route(boolean focus, boolean ready, boolean local) {
        return !focus ? RELEASE : ready && !local ? REMOTE : LOCAL;
    }

    void resume() {
        resumed = true;
        if (bound || Build.VERSION.SDK_INT < 30) return;
        PackageManager pm = activity.getPackageManager();
        if (pm.checkSignatures(activity.getPackageName(), PACKAGE) != PackageManager.SIGNATURE_MATCH) return;
        try {
            bound = activity.bindService(new Intent().setClassName(PACKAGE, PACKAGE + ".RouteService"),
                    this, Context.BIND_AUTO_CREATE);
        } catch (SecurityException unavailable) { bound = false; }
        if (!bound) retryLater();
    }

    void update(int mode) {
        desired = resumed ? mode : RELEASE;
        if (service == null) return;
        int next = desired == RELEASE || KeyboardRules.prefs(activity).getBoolean(ENABLED, true)
                ? desired : LOCAL;
        android.view.Display screen = activity.getWindow().getDecorView().getDisplay();
        int id = screen == null ? 0 : screen.getDisplayId();
        int[] local = next == REMOTE ? com.iiordanov.bVNC.ChordRules.exceptions(KeyboardRules.prefs(activity)) : new int[0];
        if (sent == next && (next == RELEASE || display == id) && java.util.Arrays.equals(local, lastLocal)) return;
        try {
            if (local.length == 0) acknowledged = service.setRoute(token, next, id);
            else {
                try { acknowledged = service.configure(token, next, id, local); }
                catch (RemoteException older) {
                    service.setRoute(token, next, id);
                    acknowledged = false;
                }
            }
            lastLocal = local;
            retries = 0;
            sent = next;
            display = id;
        } catch (RemoteException | SecurityException unavailable) { disconnected(); retryLater(); }
    }

    String status() {
        if (!KeyboardRules.prefs(activity).getBoolean(ENABLED, true)) return "协同已关闭";
        if (!bound) return "独立运行";
        return acknowledged ? "DeskKeys 已连接" : "DeskKeys 未就绪";
    }

    void pause() {
        resumed = false;
        handler.removeCallbacks(retry);
        retries = 0;
        update(RELEASE);
        if (bound) activity.unbindService(this);
        bound = false;
        disconnected();
    }

    private void disconnected() {
        service = null;
        sent = RELEASE;
        acknowledged = false;
    }

    @Override public void onServiceConnected(ComponentName name, IBinder binder) {
        if (!bound) return;
        handler.removeCallbacks(retry);
        service = IKeyRoute.Stub.asInterface(binder);
        update(desired);
    }

    @Override public void onServiceDisconnected(ComponentName name) { disconnected(); retryLater(); }

    @Override public void onBindingDied(ComponentName name) {
        disconnected();
        if (bound) activity.unbindService(this);
        bound = false;
        retryLater();
    }
}
