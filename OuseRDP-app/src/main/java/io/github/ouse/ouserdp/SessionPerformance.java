package io.github.ouse.ouserdp;

import android.net.TrafficStats;
import android.os.SystemClock;
import android.widget.TextView;
import com.iiordanov.bVNC.RemoteCanvas;
import com.undatech.opaque.RdpCommunicator;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

/** UI draws and UID traffic are sampled locally. TCP time is not input-to-screen latency. */
final class SessionPerformance implements Runnable {
    private static final ExecutorService PROBES = Executors.newSingleThreadExecutor();
    private final TextView view;
    private final RemoteCanvas canvas;
    interface Listener {
        void probe(int millis);
        String keyboard();
    }
    private final Listener listener;
    private boolean detail, display, connected;
    private RdpCommunicator backend;
    private long time, frames, bytes, nextProbe;
    private volatile int generation;
    private volatile int millis = -1;
    private volatile boolean probing;

    SessionPerformance(TextView view, RemoteCanvas canvas, Listener listener) {
        this.listener = listener;
        this.view = view;
        this.canvas = canvas;
    }

    void start(RdpCommunicator rdp, boolean display, boolean detail) {
        stop();
        if (rdp == null) return;
        backend = rdp;
        this.display = display;
        this.detail = detail;
        rdp.sampleTimings(display && detail);
        time = SystemClock.elapsedRealtime();
        frames = canvas.getDrawCount();
        bytes = TrafficStats.getUidRxBytes(android.os.Process.myUid());
        view.setText("正在采样…");
        view.setVisibility(display ? TextView.VISIBLE : TextView.GONE);
        view.postDelayed(this, 1000);
    }

    void stop() {
        generation++;
        view.removeCallbacks(this);
        view.setVisibility(TextView.GONE);
        if (backend != null) backend.sampleTimings(false);
        connected = false;
        backend = null;
        nextProbe = 0;
        millis = -1;
    }

    private void result(int token, int ms) {
        view.post(() -> {
            if (token == generation && backend != null && backend.isInNormalProtocol()) {
                millis = ms;
                listener.probe(ms);
            }
        });
    }

    private static String timing(long nanos) {
        return nanos == 0 ? "—" : String.format(Locale.ROOT, "%.2f ms", nanos / 1000000.0);
    }

    static String quality(int ms) {
        return ms < 0 ? "未测得" : ms < 80 ? "良好" : ms < 180 ? "一般" : "偏高";
    }

    @Override public void run() {
        if (backend == null) return;
        long now = SystemClock.elapsedRealtime(), elapsed = Math.max(1, now - time);
        long draws = canvas.getDrawCount(), rx = TrafficStats.getUidRxBytes(android.os.Process.myUid());
        String rate = bytes < 0 || rx < bytes ? "—" :
                String.format(Locale.ROOT, "%.2f Mbps", (rx - bytes) * 0.008 / elapsed);
        time = now;
        bytes = rx;
        long fps = (draws - frames) * 1000 / elapsed;
        frames = draws;
        if (!backend.isInNormalProtocol()) {
            if (connected) { generation++; nextProbe = 0; connected = false; }
            view.setText("等待连接");
            millis = -1;
        } else {
            connected = true;
            if (display) {
                int ms = millis;
                String line = "TCP " + (ms < 0 ? "—" : ms + " ms") + "   " + fps + " FPS   应用↓ " + rate;
                if (detail) {
                    long queue = backend.takeQueuePeak(), copy = backend.takeCopyPeak();
                    line += "\n输入排队峰值 " + timing(queue) + "   画面复制峰值 " + timing(copy)
                            + "\n" + backend.framebufferWidth() + " × " + backend.framebufferHeight()
                            + "   " + listener.keyboard();
                }
                view.setText(line);
            }
            InetSocketAddress target = backend.probeTarget();
            if (target != null && now >= nextProbe && !probing) {
                int token = generation;
                probing = true;
                nextProbe = now + 10000;
                PROBES.execute(() -> {
                    try (Socket socket = new Socket()) {
                        InetAddress ip = InetAddress.getByName(target.getHostString());
                        if (token != generation) return;
                        long start = SystemClock.elapsedRealtime();
                        socket.connect(new InetSocketAddress(ip, target.getPort()), 2000);
                        result(token, (int) (SystemClock.elapsedRealtime() - start));
                    } catch (Exception failed) {
                        result(token, -1);
                    } finally { probing = false; }
                });
            }
        }
        view.postDelayed(this, 1000);
    }
}
