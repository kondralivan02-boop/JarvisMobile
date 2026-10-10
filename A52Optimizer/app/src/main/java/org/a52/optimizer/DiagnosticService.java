package org.a52.optimizer;

import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Explicitly user-started, bounded foreground sampling; no package/process access. */
public final class DiagnosticService extends Service {
    private static final String CHANNEL = "diagnostic_session";
    private static final int NOTIFICATION_ID = 52;
    private static final long INTERVAL_MS = 2000L;
    private static final int MAX_SAMPLES = 45; // 90 seconds
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int count;
    private boolean active;
    private long expected;
    private long deadline;
    private int latestStartId;
    private final Runnable sample = new Runnable() {
        @Override public void run() {
            long now = SystemClock.elapsedRealtime();
            if (now >= deadline) { finish("background_deadline"); return; }
            long lateness = Math.max(0, now - expected);
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
            if (am == null) { finish("error_no_activity_manager"); return; }
            am.getMemoryInfo(memory);
            PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
            int thermal = Build.VERSION.SDK_INT >= 29 && power != null
                    ? power.getCurrentThermalStatus() : -1;
            append(System.currentTimeMillis() + ",background_sample," + memory.availMem + "," +
                    memory.totalMem + "," + memory.threshold + "," + memory.lowMemory + "," +
                    thermal + "," + lateness + "\n");
            count++;
            if (count >= MAX_SAMPLES) finish("background_complete");
            else {
                // Avoid a burst of back-to-back samples after main-thread stalls.
                // Missed slots remain visible through the timestamp gap and lateness.
                long next = expected + INTERVAL_MS;
                long current = SystemClock.elapsedRealtime();
                if (next <= current) {
                    long missed = (current - next) / INTERVAL_MS + 1;
                    next += missed * INTERVAL_MS;
                }
                expected = next;
                handler.postDelayed(this, Math.max(0L, next - current));
            }
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Диагностика A52",
                NotificationManager.IMPORTANCE_LOW));
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "stop".equals(intent.getAction())) {
            finish("background_stopped");
            return START_NOT_STICKY;
        }
        latestStartId = startId;
        if (active) {
            handler.removeCallbacks(sample);
            append(System.currentTimeMillis() + ",background_restarted,,,,,,\n");
        }
        active = true;
        count = 0;
        Notification notification = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_info_details)
                .setContentTitle("A52 Optimizer: диагностика")
                .setContentText("90 секунд измерений. Можно открыть ChatGPT.")
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE);
        } else startForeground(NOTIFICATION_ID, notification);
        append(System.currentTimeMillis() + ",background_start,,,,,,\n");
        deadline = SystemClock.elapsedRealtime() + 90000L;
        // Sample at t=0, 2, ..., 88 seconds: 45 samples within 90 seconds.
        expected = SystemClock.elapsedRealtime();
        handler.post(sample);
        return START_NOT_STICKY;
    }

    private void append(String line) {
        try (FileOutputStream out = openFileOutput("measurements.csv", MODE_APPEND)) {
            out.write(line.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            android.util.Log.e("A52Optimizer", "Diagnostic log write failed", e);
        }
    }

    private void finish(String phase) {
        if (!active) return;
        active = false;
        handler.removeCallbacks(sample);
        append(System.currentTimeMillis() + "," + phase + ",,,,,,\n");
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelfResult(latestStartId);
    }

    @Override public void onTimeout(int startId) { finish("background_timeout"); }
    @Override public void onDestroy() {
        if (active) finish("background_destroyed");
        handler.removeCallbacks(sample);
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
