package org.a52.optimizer;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.Handler;
import android.os.Looper;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

/** Single-action memory-pressure diagnostic; never claims to kill other apps. */
public final class MainActivity extends Activity {
    private TextView status;
    private Snapshot before;
    private boolean awaitingReturn;
    private long beforeElapsed;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean sampling;
    private int samples;
    private int lateSamples;
    private long maxDelayMs;
    private long expectedTick;
    private static final int SAMPLE_LIMIT = 30;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!sampling) return;
            long now = SystemClock.uptimeMillis();
            long delay = Math.max(0L, now - expectedTick);
            maxDelayMs = Math.max(maxDelayMs, delay);
            if (delay >= 200) lateSamples++;
            Snapshot snapshot = capture();
            appendLog("sample_" + delay + "ms", snapshot);
            samples++;
            if (samples >= SAMPLE_LIMIT) {
                sampling = false;
                render(snapshot, "30 замеров завершены. Задержки интерфейса ≥200 мс: " +
                        lateSamples + "; максимум: " + maxDelayMs + " мс. " +
                        "Это задержки интерфейса A52 Optimizer, не ChatGPT.");
            } else {
                expectedTick = now + 1000L;
                handler.postAtTime(this, expectedTick);
                render(snapshot, "Замеры: " + samples + "/30; задержки ≥200 мс: " + lateSamples);
            }
        }
    };
    private static final String LOG_FILE = "measurements.csv";

    private static final class Snapshot {
        final long available, total, threshold;
        final boolean low;
        final int thermal;
        Snapshot(long a, long t, long th, boolean l, int ts) {
            available = a; total = t; threshold = th; low = l; thermal = ts;
        }
        Snapshot(ActivityManager.MemoryInfo m, int thermalStatus) {
            thermal = thermalStatus;
            available = m.availMem;
            total = m.totalMem;
            threshold = m.threshold;
            low = m.lowMemory;
        }
    }

    private Snapshot capture() {
        ActivityManager manager = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        manager.getMemoryInfo(info);
        PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
        int thermal = android.os.Build.VERSION.SDK_INT >= 29 && power != null
                ? power.getCurrentThermalStatus() : -1;
        return new Snapshot(info, thermal);
    }

    private static String mib(long bytes) {
        return String.format(Locale.getDefault(), "%.0f МиБ", bytes / 1048576.0);
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            awaitingReturn = state.getBoolean("awaitingReturn", false);
            beforeElapsed = state.getLong("beforeElapsed", 0L);
            if (awaitingReturn) {
                if (state.containsKey("beforeAvailable")) {
                    before = new Snapshot(state.getLong("beforeAvailable"),
                            state.getLong("beforeTotal"), state.getLong("beforeThreshold"),
                            state.getBoolean("beforeLow"), state.getInt("beforeThermal", -1));
                }
            }
        }
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(36, 64, 36, 36);
        layout.setGravity(Gravity.CENTER);
        layout.setBackgroundColor(Color.rgb(245, 247, 250));
        status = new TextView(this);
        status.setTextSize(17);
        status.setTextColor(Color.DKGRAY);
        status.setGravity(Gravity.CENTER);
        layout.addView(status, new LinearLayout.LayoutParams(-1, 0, 1));
        Button button = new Button(this);
        button.setText("ОПТИМИЗИРОВАТЬ");
        layout.addView(button, new LinearLayout.LayoutParams(-1, -2));
        Button export = new Button(this);
        export.setText("ПОДЕЛИТЬСЯ ЖУРНАЛОМ");
        layout.addView(export, new LinearLayout.LayoutParams(-1, -2));
        export.setOnClickListener(v -> shareLog());
        button.setOnClickListener(v -> {
            if (sampling) {
                sampling = false;
                handler.removeCallbacks(tick);
            }
            before = capture();
            beforeElapsed = SystemClock.elapsedRealtime();
            appendLog("before", before);
            awaitingReturn = true;
            // On Android 14, ordinary apps cannot force-stop arbitrary packages.
            // Offer the real system UI, then measure the outcome on return.
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS));
            } catch (Exception e) {
                awaitingReturn = false;
                render(capture(), "Системное управление приложениями недоступно.");
            }
        });
        // A bounded foreground session continues while the user opens ChatGPT.
        button.setOnLongClickListener(v -> {
            try {
                startForegroundService(new Intent(this, DiagnosticService.class));
                render(capture(), "Запущен 90-секундный сеанс. Открой ChatGPT и воспроизведи лаги. " +
                        "После окончания вернись сюда. Это замеры системы, не самого ChatGPT.");
            } catch (RuntimeException e) {
                render(capture(), "Не удалось запустить диагностику: " + e.getClass().getSimpleName());
            }
            return true;
        });
        setContentView(layout);
        render(capture(), null);
    }

    @Override protected void onResume() {
        super.onResume();
        if (status == null) return;
        Snapshot now = capture();
        appendLog("resume", now);
        if (awaitingReturn && before != null) {
            long delta = now.available - before.available;
            String sign = delta > 0 ? "+" : delta < 0 ? "−" : "";
            render(now, "Изменение доступной RAM: " + sign + mib(Math.abs(delta)) +
                    "\nПрошло: " + ((SystemClock.elapsedRealtime() - beforeElapsed) / 1000) + " с" +
                    "\nЭто замер, а не доказательство ускорения.");
            awaitingReturn = false;
            before = null;
        } else render(now, null);
    }

    @Override protected void onPause() {
        if (sampling) {
            sampling = false;
            handler.removeCallbacks(tick);
            appendLog("sampling_interrupted", capture());
        }
        super.onPause();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(tick);
        super.onDestroy();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putBoolean("awaitingReturn", awaitingReturn);
        out.putLong("beforeElapsed", beforeElapsed);
        if (before != null) {
            out.putLong("beforeAvailable", before.available);
            out.putLong("beforeTotal", before.total);
            out.putLong("beforeThreshold", before.threshold);
            out.putBoolean("beforeLow", before.low);
            out.putInt("beforeThermal", before.thermal);
        }
        super.onSaveInstanceState(out);
    }


    private static String thermalLabel(int status) {
        switch (status) {
            case 0: return "нет ограничений";
            case 1: return "лёгкий";
            case 2: return "умеренный";
            case 3: return "сильный";
            case 4: return "критический";
            case 5: return "аварийный";
            case 6: return "выключение";
            default: return "недоступен";
        }
    }

    private void appendLog(String phase, Snapshot s) {
        try (FileOutputStream stream = openFileOutput(LOG_FILE, MODE_APPEND)) {
            String row = System.currentTimeMillis() + "," + phase + "," +
                    s.available + "," + s.total + "," + s.threshold + "," +
                    s.low + "," + s.thermal + ",\n";
            stream.write(row.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            android.util.Log.e("A52Optimizer", "Activity log write failed", e);
        }
    }

    private void shareLog() {
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            try (FileInputStream input = openFileInput(LOG_FILE)) {
                byte[] chunk = new byte[8192];
                int read;
                while ((read = input.read(chunk)) != -1) {
                    if (buffer.size() + read > 2_000_000) {
                        render(capture(), "Журнал больше 2 МБ. Экспорт остановлен, данные сохранены.");
                        return;
                    }
                    buffer.write(chunk, 0, read);
                }
            }
            if (buffer.size() == 0) {
                render(capture(), "Журнал пуст. Сначала запусти диагностику.");
                return;
            }
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("text/plain");
            share.putExtra(Intent.EXTRA_SUBJECT, "A52 Optimizer diagnostics");
            share.putExtra(Intent.EXTRA_TEXT, "time_ms,phase,available_bytes,total_bytes,threshold_bytes,low_memory,thermal_status,timer_lateness_ms\n" +
                    new String(buffer.toByteArray(), StandardCharsets.UTF_8));
            startActivity(Intent.createChooser(share, "Поделиться диагностикой"));
        } catch (Exception e) {
            render(capture(), "Журнал пока недоступен.");
        }
    }

    private void render(Snapshot s, String result) {
        String body = "A52 Optimizer · 0.6.1\n\nДоступно RAM: " + mib(s.available) +
                "\nВсего RAM: " + mib(s.total) +
                "\nПорог нехватки: " + mib(s.threshold) +
                "\nСистемный сигнал нехватки: " + (s.low ? "ДА" : "НЕТ") +
                "\nТепловой статус Android: " + thermalLabel(s.thermal) +
                "\n\nКнопка открывает список приложений. " +
                "Останови ненужные приложения в их настройках, затем вернись сюда. " +
                "ChatGPT лучше не останавливать во время работы. " +
                "RAM Plus не равен физической RAM. " +
                "Долгое нажатие кнопки: 90 секунд фоновых измерений. Кнопка ниже отправляет журнал. " +
                "Открой ChatGPT после запуска теста. Измеряются системные показатели, не FPS ChatGPT.";
        if (result != null) body += "\n\n" + result;
        status.setText(body);
    }
}
