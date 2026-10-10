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
import android.os.HandlerThread;
import android.os.PowerManager;
import android.os.SystemClock;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Explicitly user-started, bounded foreground sampling; no package/process access. */
public final class DiagnosticService extends Service {
    static final Object LOG_LOCK = new Object();
    private static final String CHANNEL = "diagnostic_session";
    private static final int NOTIFICATION_ID = 52;
    private static final long INTERVAL_MS = 2000L;
    private static final int MAX_SAMPLES = 45; // 90 seconds
    private HandlerThread worker;
    private Handler handler;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile int generation;
    private volatile int latestStartId;
    private int sessionGeneration;
    private SamplingPlan plan;
    private String scenario;
    private String session;
    private int count;
    private boolean active;
    private long expected;
    private long deadline;
    private final Runnable sample = new Runnable() {
        @Override public void run() {
            if (!active || sessionGeneration != generation) return;
            long now = SystemClock.elapsedRealtime();
            if (now >= deadline) { finish("background_deadline"); return; }
            long lateness = Math.max(0, now - expected);
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
            if (am == null) { finish("error_no_activity_manager"); return; }
            try { am.getMemoryInfo(memory); } catch (RuntimeException e) { finish("error_memory_"+e.getClass().getSimpleName()); return; }
            PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
            int thermal = -1;
            try { if(Build.VERSION.SDK_INT>=29 && power!=null) thermal=power.getCurrentThermalStatus(); }
            catch(RuntimeException e){ append(System.currentTimeMillis()+",thermal_unavailable,,,,,,\n"); }
            append(System.currentTimeMillis() + ",background_sample," + memory.availMem + "," +
                    memory.totalMem + "," + memory.threshold + "," + memory.lowMemory + "," +
                    thermal + "," + lateness + "\n");
            count++;
            {
                // Avoid a burst of back-to-back samples after main-thread stalls.
                // Missed slots remain visible through the timestamp gap and lateness.
                int skipped = plan.advance(SystemClock.elapsedRealtime());
                long next = plan.nextAt();
                long current = SystemClock.elapsedRealtime();
                if (skipped > 0) append(System.currentTimeMillis()+",missed_slots_"+skipped+",,,,,,\n");
                expected = next;
                handler.postDelayed(this, Math.max(0L, next - current));
            }
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        worker = new HandlerThread("a52-diagnostics");
        worker.start();
        handler = new Handler(worker.getLooper());
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Диагностика A52",
                NotificationManager.IMPORTANCE_LOW));
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        latestStartId = startId;
        final int token = ++generation;
        if (intent == null || "stop".equals(intent.getAction())) {
            handler.post(() -> { if (token == generation) { sessionGeneration=token; finish("background_stopped"); } });
            return START_NOT_STICKY;
        }
        final long start = SystemClock.elapsedRealtime();
        final String selected = "agent".equals(intent.getStringExtra("scenario")) ? "agent" : "chat";
        Notification notification = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_info_details)
                .setContentTitle("A52 Optimizer: диагностика")
                .setContentText("90 секунд измерений. Можно открыть ChatGPT.")
                .setOngoing(true)
                .build();
        try { if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE);
        } else startForeground(NOTIFICATION_ID, notification);
        } catch(RuntimeException e){ handler.post(() -> {if(token==generation){sessionGeneration=token;finish("error_foreground_"+e.getClass().getSimpleName());}});return START_NOT_STICKY; }
        handler.post(() -> {
            if (token != generation) return;
            handler.removeCallbacks(sample);
            if (active) append(System.currentTimeMillis()+",background_restarted,,,,,,\n");
            active = true; sessionGeneration = token; count = 0;
            scenario = selected; session = java.util.UUID.randomUUID().toString();
            plan = new SamplingPlan(start); deadline = plan.deadline(); expected = plan.nextAt();
            getSharedPreferences("diagnostic",0).edit().putBoolean("active",true).putString("scenario",scenario).putString("session",session).remove("error").apply();
            append(System.currentTimeMillis() + ",background_start,,,,,,\n");
            handler.post(sample);
        });
        return START_NOT_STICKY;
    }

    private void append(String line) {
        synchronized(LOG_LOCK) { try (FileOutputStream out = openFileOutput("measurements_v2.csv", MODE_APPEND)) {
            if(out.getChannel().size()==0) out.write("time_ms,phase,available_bytes,total_bytes,threshold_bytes,low_memory,thermal_status,timer_lateness_ms,scenario,session,time_utc,elapsed_realtime_ms,own_process_trim_level\n".getBytes(StandardCharsets.UTF_8));
            ActivityManager.RunningAppProcessInfo own = new ActivityManager.RunningAppProcessInfo();
            ActivityManager.getMyMemoryState(own);
            String row = line.trim()+","+CsvCodec.cell(scenario)+","+CsvCodec.cell(session)+","+java.time.Instant.now()+","+SystemClock.elapsedRealtime()+","+own.lastTrimLevel+"\n";
            out.write(row.getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            getSharedPreferences("diagnostic",0).edit().putString("error",e.getClass().getSimpleName()).apply();
            android.util.Log.e("A52Optimizer", "Diagnostic log write failed", e);
        }
        }
    }

    private void finish(String phase) {
        final int token=sessionGeneration, id=latestStartId;
        if(token!=generation)return;
        active = false;
        handler.removeCallbacks(sample);
        append(System.currentTimeMillis() + "," + phase + ",,,,,,\n");
        getSharedPreferences("diagnostic",0).edit().putBoolean("active",false).putString("result",phase).putInt("samples",count).apply();
        main.post(() -> { if (token == generation) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelfResult(id); } });
    }

    @Override public void onTimeout(int startId) { handler.post(() -> { if(startId==latestStartId) finish("background_timeout"); }); }
    @Override public void onDestroy() {
        ++generation;
        handler.post(() -> { active=false; handler.removeCallbacksAndMessages(null); worker.quitSafely();
            if(session!=null && session.equals(getSharedPreferences("diagnostic",0).getString("session","")))
                getSharedPreferences("diagnostic",0).edit().putBoolean("active",false).apply(); });
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
